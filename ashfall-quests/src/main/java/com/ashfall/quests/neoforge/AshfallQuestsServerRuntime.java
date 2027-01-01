package com.ashfall.quests.neoforge;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.command.QuestCommands;
import com.ashfall.quests.command.TeamCommands;
import com.ashfall.quests.engine.CustomQuestTaskEvent;
import com.ashfall.quests.engine.ProgressDelta;
import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.engine.QuestProgressSavedData;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestFiles;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.QuestTask.WorldTask;
import com.ashfall.quests.model.RawData;
import com.ashfall.quests.model.RewardOptions.AutoClaim;
import com.ashfall.quests.network.BookChunkPayload;
import com.ashfall.quests.network.QuestProgressDeltaPayload;
import com.ashfall.quests.network.TeamDeltaPayload;
import com.ashfall.quests.team.QuestTeam;
import com.ashfall.quests.team.TeamDelta;
import com.ashfall.quests.team.TeamRegistry;
import com.ashfall.quests.team.TeamSavedData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Runs the quest book on the server: loads it, tells the {@link QuestProgressEngine} what players do, hands out
 * rewards and keeps the clients up to date.
 */
public final class AshfallQuestsServerRuntime {

    private static final int MAX_LOGGED_PROBLEMS = 40;
    /** A player's game asks for the book again only after a change of language. */
    private static final int MIN_TICKS_BETWEEN_BOOK_REQUESTS = 20;

    /** Result of loading the book, for the log and the reload command. */
    public record LoadResult(QuestBook book, List<String> problems) {
    }

    private record AutoClaimJob(UUID teamId, Set<String> questIds) {
    }

    private static volatile MinecraftServer activeServer;
    private static volatile TeamRegistry teamRegistry = new TeamRegistry();
    private static volatile QuestProgressEngine engine = new QuestProgressEngine(QuestBook.empty(), teamRegistry);

    // Only used on the server thread
    private static QuestFiles files = QuestFiles.EMPTY;
    private static final Map<String, byte[]> PACKED_BY_LOCALE = new HashMap<>();
    private static final Map<UUID, PlayerWatcher> WATCHERS = new LinkedHashMap<>();
    private static final Map<UUID, Integer> LAST_BOOK_REQUEST = new HashMap<>();
    private static final List<AutoClaimJob> AUTO_CLAIMS = new ArrayList<>();

    private AshfallQuestsServerRuntime() {
    }

    public static TeamRegistry teams() {
        return teamRegistry;
    }

    public static QuestProgressEngine engine() {
        return engine;
    }

    public static QuestBook book() {
        return engine.book();
    }

    public static void registerGameEvents(IEventBus gameBus) {
        // Low priority: other mods have registered their commands by then, so /ftbquests is only added if it is free.
        gameBus.addListener(EventPriority.LOWEST, AshfallQuestsServerRuntime::onRegisterCommands);
        gameBus.addListener(AshfallQuestsServerRuntime::onServerStarted);
        gameBus.addListener(AshfallQuestsServerRuntime::onServerStopping);
        gameBus.addListener(AshfallQuestsServerRuntime::onServerTickPost);
        gameBus.addListener(AshfallQuestsServerRuntime::onPlayerLoggedIn);
        gameBus.addListener(AshfallQuestsServerRuntime::onPlayerLoggedOut);
        gameBus.addListener(AshfallQuestsServerRuntime::onPlayerCloned);
        gameBus.addListener(AshfallQuestsServerRuntime::onItemCrafted);
        gameBus.addListener(AshfallQuestsServerRuntime::onDimensionChanged);
        gameBus.addListener(EventPriority.LOWEST, AshfallQuestsServerRuntime::onLivingDeath);
    }

    // -------------------------------------------------------------- quest book

    private static LoadResult loadBook() {
        List<String> problems = new ArrayList<>();
        QuestBook book = QuestBook.empty();
        PACKED_BY_LOCALE.clear();
        try {
            files = QuestFiles.find(FMLPaths.CONFIGDIR.get());
            book = files.parse("en_us", problems);
        } catch (IOException | RuntimeException e) {
            files = QuestFiles.EMPTY;
            problems.add("The quest book cannot be loaded: " + e);
            AshfallQuests.LOGGER.error("The quest book cannot be loaded", e);
        }
        problems.stream().limit(MAX_LOGGED_PROBLEMS).forEach(p -> AshfallQuests.LOGGER.warn("Quest book: {}", p));
        if (problems.size() > MAX_LOGGED_PROBLEMS) {
            AshfallQuests.LOGGER.warn("Quest book: {} more problems", problems.size() - MAX_LOGGED_PROBLEMS);
        }
        AshfallQuests.LOGGER.info("Loaded quest book '{}' from {}: {} chapters, {} quests, {} tasks, {} rewards, "
                        + "{} reward tables", book.title(), book.settings().description(), book.chapters().size(),
                book.questsById().size(), book.tasksById().size(), book.rewardsById().size(),
                book.rewardTables().size());
        return new LoadResult(book, problems);
    }

    /** Reads the quest files again and sends them to everyone. */
    public static LoadResult reloadBook() {
        LoadResult result = loadBook();
        engine.reloadBook(result.book());
        for (PlayerWatcher watcher : WATCHERS.values()) {
            sendBook(watcher.player(), watcher.player().clientInformation().language());
            watcher.recheckInventory();
        }
        return result;
    }

    private static void sendBook(ServerPlayer player, String locale) {
        byte[] packed = PACKED_BY_LOCALE.computeIfAbsent(locale, l -> files.forLocale(l).pack());
        int total = Math.ceilDiv(packed.length, BookChunkPayload.MAX_BYTES);
        for (int i = 0; i < total; i++) {
            int from = i * BookChunkPayload.MAX_BYTES;
            byte[] part = Arrays.copyOfRange(packed, from,
                    Math.min(packed.length, from + BookChunkPayload.MAX_BYTES));
            PacketDistributor.sendToPlayer(player, new BookChunkPayload(i, total, part));
        }
    }

    public static void handleBookRequest(ServerPlayer player, String locale) {
        int now = player.level().getServer().getTickCount();
        Integer last = LAST_BOOK_REQUEST.put(player.getUUID(), now);
        // The locale comes from the client, so only known ones get a place in the cache.
        boolean known = PACKED_BY_LOCALE.containsKey(locale) || PACKED_BY_LOCALE.size() < 200;
        if (known && locale.matches("[a-z0-9_]{2,16}")
                && (last == null || now - last >= MIN_TICKS_BETWEEN_BOOK_REQUESTS)) {
            sendBook(player, locale);
        }
    }

    // ------------------------------------------------------------------ events

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        TeamCommands.register(event.getDispatcher());
        QuestCommands.register(event.getDispatcher());
    }

    private static void onServerStarted(ServerStartedEvent event) {
        activeServer = event.getServer();
        WATCHERS.clear();
        AUTO_CLAIMS.clear();
        LAST_BOOK_REQUEST.clear();
        GameItems.useRegistries(activeServer.registryAccess());
        ServerLevel overworld = activeServer.overworld();

        TeamSavedData teamData = TeamSavedData.get(overworld);
        teamRegistry = teamData.registry();
        engine = new QuestProgressEngine(loadBook().book(), teamRegistry);
        engine.setItemExists(GameItems::exists);
        QuestProgressSavedData.get(overworld).bind(engine);

        teamRegistry.addDeltaListener(AshfallQuestsServerRuntime::broadcastTeamDelta);
        engine.addDeltaListener(AshfallQuestsServerRuntime::onProgress);
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        activeServer = null;
        WATCHERS.clear();
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        QuestTeam team = teamRegistry.ensureSoloTeam(player.getUUID(), player.getGameProfile().name());
        WATCHERS.put(player.getUUID(), new PlayerWatcher(player));
        sendBook(player, player.clientInformation().language());
        PacketDistributor.sendToPlayer(player, new TeamDeltaPayload(teamRegistry.fullSnapshotDelta()));
        sendFullProgressToPlayer(player, team.teamId());

        engine.onDimensionEntered(player.getUUID(), player.level().dimension().identifier().toString());
        engine.completeQuestsWithoutTasks(player.getUUID());
        // Quests that the team completed while this player was away
        giveAutomaticRewards(player, engine.getProgressForPlayer(player.getUUID()).allCompletedQuests().keySet());
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        WATCHERS.remove(event.getEntity().getUUID());
        LAST_BOOK_REQUEST.remove(event.getEntity().getUUID());
    }

    /** After death and after the End, the player is a new object. */
    private static void onPlayerCloned(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player && WATCHERS.containsKey(player.getUUID())) {
            WATCHERS.put(player.getUUID(), new PlayerWatcher(player));
        }
    }

    private static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.getCrafting().isEmpty()) {
            engine.onItemCrafted(player.getUUID(),
                    GameItems.view(0, event.getCrafting(), player.registryAccess()));
        }
    }

    private static void onDimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            engine.onDimensionEntered(player.getUUID(), event.getTo().identifier().toString());
        }
    }

    private static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Entity killed = event.getEntity();
        for (WorldTask task : engine.openTasks(player.getUUID(), WorldTask.class)) {
            if (task.kind() == WorldTask.Kind.KILL && isWanted(killed, task)) {
                engine.addProgress(player.getUUID(), task, 1L);
            }
        }
    }

    private static boolean isWanted(Entity killed, WorldTask task) {
        String target = task.target();
        Identifier id = Identifier.tryParse(target.startsWith("#") ? target.substring(1) : target);
        String name = RawData.string(task.data(), "custom_name", "");
        return id != null
                && (target.startsWith("#") ? killed.typeHolder().is(TagKey.create(Registries.ENTITY_TYPE, id))
                : killed.typeHolder().is(id))
                && (name.isEmpty() || killed.getName().getString().equals(name));
    }

    /**
     * Fires {@link CustomQuestTaskEvent} for all matching custom tasks of a player.
     */
    public static void evaluateCustomTasks(ServerPlayer player, String customKey) {
        for (QuestTask.CustomTask task : engine.openTasks(player.getUUID(), QuestTask.CustomTask.class)) {
            if (customKey == null || customKey.equals(task.customKey())) {
                evaluateCustomTask(player, task);
            }
        }
    }

    static void evaluateCustomTask(ServerPlayer player, QuestTask.CustomTask task) {
        long current = engine.getProgressForPlayer(player.getUUID()).getTaskProgress(task.id());
        CustomQuestTaskEvent event = new CustomQuestTaskEvent(player, task, current);
        NeoForge.EVENT_BUS.post(event);
        engine.addProgress(player.getUUID(), task, event.getDeltaProgress());
    }

    private static void onServerTickPost(ServerTickEvent.Post event) {
        if (activeServer == null) {
            return;
        }
        for (PlayerWatcher watcher : List.copyOf(WATCHERS.values())) {
            if (!watcher.player().hasDisconnected()) {
                watcher.tick(engine);
            }
        }
        if (!AUTO_CLAIMS.isEmpty()) {
            List<AutoClaimJob> jobs = List.copyOf(AUTO_CLAIMS);
            AUTO_CLAIMS.clear();
            for (AutoClaimJob job : jobs) {
                for (ServerPlayer member : onlineMembers(job.teamId())) {
                    giveAutomaticRewards(member, job.questIds());
                    // The next quests may ask for something the player already carries.
                    PlayerWatcher watcher = WATCHERS.get(member.getUUID());
                    if (watcher != null) {
                        watcher.recheckInventory();
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------- tasks

    /** The player clicked a task in the quest book. */
    public static void handleTaskClick(ServerPlayer player, String taskId) {
        QuestTask task = engine.book().task(taskId);
        switch (task) {
            case null -> {
            }
            case QuestTask.CheckmarkTask ignored -> engine.completeCheckmark(player.getUUID(), taskId);
            case QuestTask.ItemTask item when item.consumeItems() || item.taskScreenOnly() ->
                    engine.submit(player.getUUID(), item, missing -> takeItems(player, item, missing));
            case QuestTask.FluidTask fluid ->
                    engine.submit(player.getUUID(), fluid, missing -> takeFluid(player, fluid.fluidId(), missing));
            case WorldTask world when world.kind() == WorldTask.Kind.ENERGY ->
                    engine.submit(player.getUUID(), world, missing -> takeEnergy(player, missing));
            case WorldTask world when world.kind() == WorldTask.Kind.XP -> engine.submit(player.getUUID(), world,
                    missing -> takeExperience(player, world.target().equals("points"), missing));
            case QuestTask.CustomTask custom when engine.isOpen(custom, player.getUUID()) ->
                    evaluateCustomTask(player, custom);
            default -> {
            }
        }
    }

    private static long takeItems(ServerPlayer player, QuestTask.ItemTask task, long wanted) {
        Inventory inventory = player.getInventory();
        long missing = wanted;
        for (int slot = 0; slot < inventory.getContainerSize() && missing > 0L; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            var view = GameItems.view(slot, stack, player.registryAccess());
            if (task.matcher().matches(view.itemId(), view.tags(), view.components())) {
                int take = (int) Math.min(missing, stack.getCount());
                inventory.removeItem(slot, take);
                missing -= take;
            }
        }
        return wanted - missing;
    }

    private static long takeFluid(ServerPlayer player, String fluidId, long wanted) {
        long missing = wanted;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && missing > 0L; slot++) {
            ResourceHandler<FluidResource> tank =
                    ItemAccess.forPlayerSlot(player, slot).getCapability(Capabilities.Fluid.ITEM);
            if (tank == null) {
                continue;
            }
            for (int i = 0; i < tank.size() && missing > 0L; i++) {
                FluidResource fluid = tank.getResource(i);
                if (!fluid.isEmpty()
                        && BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString().equals(fluidId)) {
                    int amount = (int) Math.min(missing, Integer.MAX_VALUE);
                    int got;
                    try (Transaction transaction = Transaction.openRoot()) {
                        got = tank.extract(fluid, amount, transaction);
                        transaction.commit();
                    }
                    if (got == 0) {
                        // A bucket can only be emptied as a whole; what is too much is lost, as in FTB Quests.
                        try (Transaction transaction = Transaction.openRoot()) {
                            int all = (int) Math.min(tank.getAmountAsLong(i), Integer.MAX_VALUE);
                            got = tank.extract(fluid, all, transaction);
                            transaction.commit();
                        }
                    }
                    missing -= Math.min(missing, got);
                }
            }
        }
        return wanted - missing;
    }

    private static long takeEnergy(ServerPlayer player, long wanted) {
        long missing = wanted;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && missing > 0L; slot++) {
            EnergyHandler battery = ItemAccess.forPlayerSlot(player, slot).getCapability(Capabilities.Energy.ITEM);
            if (battery != null) {
                try (Transaction transaction = Transaction.openRoot()) {
                    missing -= battery.extract((int) Math.min(missing, Integer.MAX_VALUE), transaction);
                    transaction.commit();
                }
            }
        }
        return wanted - missing;
    }

    private static long takeExperience(ServerPlayer player, boolean points, long wanted) {
        if (!points) {
            int levels = (int) Math.min(wanted, player.experienceLevel);
            player.giveExperienceLevels(-levels);
            return levels;
        }
        // The game's own total is not reliable once levels were spent, so it is added up.
        long held = Math.round(player.experienceProgress * player.getXpNeededForNextLevel());
        int level = player.experienceLevel;
        for (player.experienceLevel = 0; player.experienceLevel < level; player.experienceLevel++) {
            held += player.getXpNeededForNextLevel();
        }
        int taken = (int) Math.min(wanted, held);
        player.giveExperiencePoints(-taken);
        return taken;
    }

    // ----------------------------------------------------------------- rewards

    public static void handleRewardClaim(ServerPlayer player, String rewardId, boolean claimAll, int choice) {
        QuestProgressEngine.ClaimResult result = claimAll
                ? engine.claimAllRewards(player.getUUID())
                : engine.claimReward(player.getUUID(), rewardId, choice);
        RewardGiver.give(player, result.grants(), true);
    }

    private static void giveAutomaticRewards(ServerPlayer player, Collection<String> questIds) {
        List<String> quests = List.copyOf(questIds);
        for (AutoClaim mode : List.of(AutoClaim.ENABLED, AutoClaim.NO_TOAST, AutoClaim.INVISIBLE)) {
            RewardGiver.give(player, engine.claimAutomatic(player.getUUID(), quests, mode).grants(),
                    mode == AutoClaim.ENABLED);
        }
    }

    public static void handlePin(ServerPlayer player, String questId, boolean pinned) {
        if (engine.book().quest(questId) != null) {
            TeamQuestProgress progress = engine.getProgressForPlayer(player.getUUID());
            progress.setPinned(player.getUUID(), questId, pinned);
            QuestProgressSavedData.get(player.level().getServer().overworld()).setDirty();
        }
    }

    // -------------------------------------------------------------------- sync

    private static List<ServerPlayer> onlineMembers(UUID teamId) {
        MinecraftServer server = activeServer;
        if (server == null) {
            return List.of();
        }
        return teamRegistry.getTeam(teamId).map(QuestTeam::members).orElse(Set.of()).stream()
                .map(id -> server.getPlayerList().getPlayer(id)).filter(java.util.Objects::nonNull).toList();
    }

    private static void onProgress(ProgressDelta delta) {
        for (ServerPlayer member : onlineMembers(delta.teamId())) {
            PacketDistributor.sendToPlayer(member, new QuestProgressDeltaPayload(delta, delta.fullSnapshot()
                    ? stateOf(delta.teamId(), member.getUUID()) : QuestProgressDeltaPayload.PlayerState.EMPTY));
        }
        // Rewards can run commands that change progress again, so they wait until this change is through.
        if (!delta.fullSnapshot() && !delta.newlyCompletedQuests().isEmpty()) {
            AUTO_CLAIMS.add(new AutoClaimJob(delta.teamId(), Set.copyOf(delta.newlyCompletedQuests().keySet())));
        }
    }

    private static void broadcastTeamDelta(TeamDelta delta) {
        MinecraftServer server = activeServer;
        if (server == null) {
            return;
        }
        PacketDistributor.sendToAllPlayers(new TeamDeltaPayload(delta));
        if (delta.kind() == TeamDelta.Kind.PLAYER_MOVED && delta.playerId() != null && delta.newTeamId() != null) {
            ServerPlayer moved = server.getPlayerList().getPlayer(delta.playerId());
            if (moved != null) {
                sendFullProgressToPlayer(moved, delta.newTeamId());
            }
        }
    }

    private static void sendFullProgressToPlayer(ServerPlayer player, UUID teamId) {
        PacketDistributor.sendToPlayer(player, new QuestProgressDeltaPayload(
                engine.fullSnapshotDelta(teamId), stateOf(teamId, player.getUUID())));
    }

    private static QuestProgressDeltaPayload.PlayerState stateOf(UUID teamId, UUID playerId) {
        TeamQuestProgress progress = engine.getOrCreateProgress(teamId);
        Set<String> claimed = new LinkedHashSet<>(progress.allTeamClaimedRewards());
        claimed.addAll(progress.allPlayerClaimedRewards().getOrDefault(playerId, Set.of()));
        // Seconds instead of a time, because the clock of the player's computer may differ.
        Map<String, Long> cooldowns = new LinkedHashMap<>();
        long now = System.currentTimeMillis();
        progress.allCooldowns().forEach((quest, until) -> {
            if (until > now) {
                cooldowns.put(quest, Math.ceilDiv(until - now, 1000L));
            }
        });
        return new QuestProgressDeltaPayload.PlayerState(
                claimed, progress.pinnedQuests(playerId), cooldowns, progress.rewardsBlocked());
    }
}
