package com.ashfall.quests.neoforge;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.command.TeamCommands;
import com.ashfall.quests.engine.CustomQuestTaskEvent;
import com.ashfall.quests.engine.DirtySlotInventoryTracker;
import com.ashfall.quests.engine.ProgressDelta;
import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.engine.QuestProgressSavedData;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestBookJsonCodec;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.network.QuestProgressDeltaPayload;
import com.ashfall.quests.network.TeamDeltaPayload;
import com.ashfall.quests.team.QuestTeam;
import com.ashfall.quests.team.TeamDelta;
import com.ashfall.quests.team.TeamRegistry;
import com.ashfall.quests.team.TeamSavedData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side coordinator wiring {@link TeamRegistry}, {@link QuestProgressEngine},
 * {@link DirtySlotInventoryTracker}, NeoForge events, and incremental packet broadcasts.
 */
public final class AshfallQuestsServerRuntime {

    private static volatile MinecraftServer activeServer;
    private static volatile TeamRegistry teamRegistry = new TeamRegistry();
    private static volatile QuestProgressEngine engine = new QuestProgressEngine(QuestBook.empty(), teamRegistry);
    private static final DirtySlotInventoryTracker INVENTORY_TRACKER = new DirtySlotInventoryTracker(5);
    private static long serverTickCounter = 0L;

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

    public static Path configDirectory() {
        return FMLPaths.CONFIGDIR.get().resolve(AshfallQuests.MOD_ID);
    }

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(AshfallQuestsServerRuntime::onRegisterCommands);
        gameBus.addListener(AshfallQuestsServerRuntime::onServerStarted);
        gameBus.addListener(AshfallQuestsServerRuntime::onServerStopping);
        gameBus.addListener(AshfallQuestsServerRuntime::onServerTickPost);
        gameBus.addListener(AshfallQuestsServerRuntime::onPlayerLoggedIn);
        gameBus.addListener(AshfallQuestsServerRuntime::onPlayerLoggedOut);
        gameBus.addListener(AshfallQuestsServerRuntime::onItemPickup);
        gameBus.addListener(AshfallQuestsServerRuntime::onItemCrafted);
        gameBus.addListener(AshfallQuestsServerRuntime::onContainerClosed);
        gameBus.addListener(AshfallQuestsServerRuntime::onAdvancementEarned);
        gameBus.addListener(AshfallQuestsServerRuntime::onDimensionChanged);
    }

    public static int reloadBookFromConfig() {
        try {
            QuestBook loaded = QuestBookJsonCodec.loadFromDirectory(configDirectory());
            engine.reloadBook(loaded);
            AshfallQuests.LOGGER.info("Loaded {} quest chapters ({} quests) from {}",
                    loaded.chapters().size(), loaded.questsById().size(), configDirectory());
            return loaded.chapters().size();
        } catch (IOException e) {
            AshfallQuests.LOGGER.error("Failed to load Ashfall quest book from {}", configDirectory(), e);
            return 0;
        }
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        TeamCommands.register(event.getDispatcher());
    }

    private static void onServerStarted(ServerStartedEvent event) {
        activeServer = event.getServer();
        serverTickCounter = 0L;
        ServerLevel overworld = activeServer.overworld();

        TeamSavedData teamData = TeamSavedData.get(overworld);
        teamRegistry = teamData.registry();

        QuestBook loadedBook;
        try {
            loadedBook = QuestBookJsonCodec.loadFromDirectory(configDirectory());
        } catch (IOException e) {
            AshfallQuests.LOGGER.error("Failed to load quest book on server start; falling back to empty book.", e);
            loadedBook = QuestBook.empty();
        }

        engine = new QuestProgressEngine(loadedBook, teamRegistry);
        QuestProgressSavedData progressData = QuestProgressSavedData.get(overworld);
        progressData.bind(engine);

        teamRegistry.addDeltaListener(AshfallQuestsServerRuntime::broadcastTeamDelta);
        engine.addDeltaListener(AshfallQuestsServerRuntime::broadcastProgressDelta);

        AshfallQuests.LOGGER.info("Ashfall Quests server runtime ready: {} chapters, {} quests, {} tasks, {} rewards",
                loadedBook.chapters().size(),
                loadedBook.questsById().size(),
                loadedBook.tasksById().size(),
                loadedBook.rewardsById().size());
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        activeServer = null;
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) {
            return;
        }
        QuestTeam team = teamRegistry.ensureSoloTeam(sp.getUUID(), sp.getGameProfile().name());
        PacketDistributor.sendToPlayer(sp, new TeamDeltaPayload(teamRegistry.fullSnapshotDelta()));
        sendFullProgressToPlayer(sp, team.teamId());

        // Check current dimension and schedule initial inventory check
        Identifier dimId = sp.level().dimension().identifier();
        engine.onDimensionEntered(sp.getUUID(), dimId.toString());
        INVENTORY_TRACKER.markAllDirty(sp.getUUID());
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        INVENTORY_TRACKER.removePlayer(event.getEntity().getUUID());
    }

    private static void onItemPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer sp) {
            INVENTORY_TRACKER.markAllDirty(sp.getUUID());
        }
    }

    private static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            INVENTORY_TRACKER.markAllDirty(sp.getUUID());
        }
    }

    private static void onContainerClosed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            INVENTORY_TRACKER.markAllDirty(sp.getUUID());
        }
    }

    private static void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            String advId = event.getAdvancement().id().toString();
            engine.onAdvancementEarned(sp.getUUID(), advId, null);
        }
    }

    private static void onDimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            String dimId = event.getTo().identifier().toString();
            engine.onDimensionEntered(sp.getUUID(), dimId);
        }
    }

    /**
     * Marks a specific inventory slot dirty for throttled quest evaluation (zero idle scan overhead).
     */
    public static void markPlayerSlotDirty(ServerPlayer player, int slot) {
        INVENTORY_TRACKER.markSlotDirty(player.getUUID(), slot);
    }

    /**
     * Fires {@link CustomQuestTaskEvent} for all matching custom tasks of a player.
     */
    public static void evaluateCustomTasks(ServerPlayer player, String customKey) {
        TeamQuestProgress prog = engine.getProgressForPlayer(player.getUUID());
        for (QuestTask task : engine.book().tasksById().values()) {
            if (task instanceof QuestTask.CustomTask ct
                    && (customKey == null || customKey.equals(ct.customKey()))) {
                long cur = prog.getTaskProgress(ct.id());
                if (cur < ct.maxProgress()) {
                    CustomQuestTaskEvent evt = new CustomQuestTaskEvent(player, ct, cur);
                    NeoForge.EVENT_BUS.post(evt);
                    if (evt.getDeltaProgress() > 0L) {
                        engine.advanceCustomTask(player.getUUID(), ct.id(), evt.getDeltaProgress());
                    }
                }
            }
        }
    }

    private static void onServerTickPost(ServerTickEvent.Post event) {
        serverTickCounter++;
        MinecraftServer server = activeServer;
        if (server == null) {
            return;
        }
        INVENTORY_TRACKER.flushDue(serverTickCounter, (playerId, dirtySlots) -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(playerId);
            if (sp != null) {
                evaluatePlayerInventoryAndFluids(sp, dirtySlots);
            }
        });
    }

    private static void evaluatePlayerInventoryAndFluids(ServerPlayer player, BitSet dirtySlots) {
        Inventory inv = player.getInventory();
        int size = inv.getContainerSize();
        List<QuestProgressEngine.InventoryItemView> items = new ArrayList<>();
        List<QuestProgressEngine.FluidContainerView> fluids = new ArrayList<>();

        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            Set<String> tags = new LinkedHashSet<>();
            stack.typeHolder().tags().forEach(tagKey -> tags.add(tagKey.location().toString()));
            items.add(new QuestProgressEngine.InventoryItemView(slot, itemId.toString(), stack.getCount(), tags, Map.of()));

            // Inspect fluid capability via NeoForge 26.4 Transfer API
            ResourceHandler<FluidResource> fluidHandler =
                    ItemAccess.forPlayerSlot(player, slot).getCapability(Capabilities.Fluid.ITEM);
            if (fluidHandler != null) {
                int tanks = fluidHandler.size();
                for (int t = 0; t < tanks; t++) {
                    FluidResource res = fluidHandler.getResource(t);
                    long amt = fluidHandler.getAmountAsLong(t);
                    if (!res.isEmpty() && amt > 0L) {
                        Fluid fluid = res.getFluid();
                        Identifier fluidId = BuiltInRegistries.FLUID.getKey(fluid);
                        fluids.add(new QuestProgressEngine.FluidContainerView(slot, fluidId.toString(), amt));
                    }
                }
            }
        }

        engine.evaluateInventory(player.getUUID(), items, (task, needed) -> consumeMatchingItems(player, task, needed));
        if (!fluids.isEmpty()) {
            engine.evaluateFluids(player.getUUID(), fluids);
        }
    }

    private static long consumeMatchingItems(ServerPlayer player, QuestTask.ItemTask task, long needed) {
        Inventory inv = player.getInventory();
        long remaining = needed;
        for (int slot = 0; slot < inv.getContainerSize() && remaining > 0L; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            Set<String> tags = new LinkedHashSet<>();
            stack.typeHolder().tags().forEach(tagKey -> tags.add(tagKey.location().toString()));
            if (task.matcher().matches(itemId.toString(), tags, Map.of())) {
                int take = (int) Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        return needed - remaining;
    }

    public static void handleCheckmarkClick(ServerPlayer player, String taskId) {
        engine.completeCheckmark(player.getUUID(), taskId);
    }

    public static void handleRewardClaim(ServerPlayer player, String rewardId, boolean claimAll) {
        QuestProgressEngine.ClaimResult result = claimAll
                ? engine.claimAllRewards(player.getUUID())
                : engine.claimReward(player.getUUID(), rewardId);
        if (!result.success()) {
            return;
        }
        for (QuestProgressEngine.GrantedReward grant : result.grants()) {
            switch (grant) {
                case QuestProgressEngine.GrantedReward.Xp xp -> {
                    if (xp.xpPoints() > 0) {
                        player.giveExperiencePoints(xp.xpPoints());
                    }
                    if (xp.xpLevels() > 0) {
                        player.giveExperienceLevels(xp.xpLevels());
                    }
                }
                case QuestProgressEngine.GrantedReward.Items itemGrant -> giveItems(player, itemGrant);
            }
        }
    }

    private static void giveItems(ServerPlayer player, QuestProgressEngine.GrantedReward.Items grant) {
        Identifier id = Identifier.tryParse(grant.itemId());
        if (id == null) {
            return;
        }
        Item item = BuiltInRegistries.ITEM.getValue(id);
        int remaining = grant.count();
        int maxStack = Math.max(1, item.getDefaultMaxStackSize());
        while (remaining > 0) {
            int batch = Math.min(remaining, maxStack);
            ItemStack stack = new ItemStack(item, batch);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false, Prediction.SERVER_ONLY);
            }
            remaining -= batch;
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

    private static void broadcastProgressDelta(ProgressDelta delta) {
        MinecraftServer server = activeServer;
        if (server == null) {
            return;
        }
        QuestTeam team = teamRegistry.getTeam(delta.teamId()).orElse(null);
        if (team == null) {
            return;
        }
        for (UUID memberId : team.members()) {
            ServerPlayer sp = server.getPlayerList().getPlayer(memberId);
            if (sp != null) {
                Set<String> claims = delta.fullSnapshot()
                        ? collectPlayerClaimedSet(delta.teamId(), memberId)
                        : Set.of();
                PacketDistributor.sendToPlayer(sp, new QuestProgressDeltaPayload(delta, claims));
            }
        }
    }

    private static void sendFullProgressToPlayer(ServerPlayer sp, UUID teamId) {
        ProgressDelta snap = engine.fullSnapshotDelta(teamId);
        Set<String> claims = collectPlayerClaimedSet(teamId, sp.getUUID());
        PacketDistributor.sendToPlayer(sp, new QuestProgressDeltaPayload(snap, claims));
    }

    private static Set<String> collectPlayerClaimedSet(UUID teamId, UUID playerId) {
        TeamQuestProgress prog = engine.getOrCreateProgress(teamId);
        Set<String> out = new LinkedHashSet<>(prog.allTeamClaimedRewards());
        Set<String> perPlayer = prog.allPlayerClaimedRewards().get(playerId);
        if (perPlayer != null) {
            out.addAll(perPlayer);
        }
        return out;
    }
}
