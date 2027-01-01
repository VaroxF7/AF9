package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.engine.ProgressDelta;
import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestFiles;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.RewardOptions.AutoClaim;
import com.ashfall.quests.neoforge.GameItems;
import com.ashfall.quests.network.BookChunkPayload;
import com.ashfall.quests.network.PinQuestPayload;
import com.ashfall.quests.network.QuestProgressDeltaPayload.PlayerState;
import com.ashfall.quests.network.RequestBookPayload;
import com.ashfall.quests.team.TeamDelta;
import com.ashfall.quests.team.TeamRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * What the client knows about the quest book and the progress of the player's team. The server sends both; nothing is
 * read from the player's own config folder. Everything here belongs to the client thread.
 */
public final class AshfallQuestsClientState {

    private static QuestBook book = QuestBook.empty();
    private static DependencyGraph graph = new DependencyGraph(book);
    private static String bookLocale = "";
    private static ByteArrayOutputStream incomingBook = new ByteArrayOutputStream();
    /** Counts the books asked for, so that a slow older one cannot replace a newer one. */
    private static int bookVersion;
    private static int progressVersion;

    private static final TeamRegistry TEAMS = new TeamRegistry();
    private static TeamQuestProgress localProgress = new TeamQuestProgress(new UUID(0L, 0L));
    private static final Set<String> CLAIMED = new LinkedHashSet<>();
    private static final Set<String> PINNED = new LinkedHashSet<>();
    private static final Map<String, Long> COOLDOWNS = new HashMap<>();

    private AshfallQuestsClientState() {
    }

    // -------------------------------------------------------------------- book

    public static QuestBook book() {
        return book;
    }

    public static DependencyGraph graph() {
        return graph;
    }

    /** Changes whenever something changed that decides what the quest book shows. */
    static int version() {
        return progressVersion;
    }

    public static void onBookChunk(BookChunkPayload chunk) {
        if (chunk.index() == 0) {
            incomingBook = new ByteArrayOutputStream();
        }
        incomingBook.writeBytes(chunk.bytes());
        if (chunk.index() != chunk.total() - 1) {
            return;
        }
        byte[] packed = incomingBook.toByteArray();
        incomingBook = new ByteArrayOutputStream();
        Minecraft mc = Minecraft.getInstance();
        String locale = mc.getLanguageManager().getSelected();
        bookLocale = locale;
        if (!mc.hasSingleplayerServer() && mc.level != null) {
            GameItems.useRegistries(mc.level.registryAccess());
        }
        int version = ++bookVersion;
        // Large books take a moment to read, so the game does not wait for it.
        CompletableFuture.supplyAsync(() -> {
            try {
                List<String> problems = new ArrayList<>();
                return QuestFiles.unpack(packed).parse(locale, problems);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }).whenCompleteAsync((loaded, error) -> {
            if (error != null) {
                AshfallQuests.LOGGER.error("The quest book sent by the server cannot be read", error);
            } else if (version == bookVersion) {
                setBook(loaded);
            }
        }, mc);
    }

    private static void setBook(QuestBook loaded) {
        book = loaded;
        graph = new DependencyGraph(loaded);
        progressVersion++;
        QuestLabels.forget();
        if (Minecraft.getInstance().gui.screen() instanceof QuestBookScreen screen) {
            screen.onBookChanged();
        }
    }

    /** Asks for the texts in the new language after the player switched it. */
    static void checkLanguage() {
        String locale = Minecraft.getInstance().getLanguageManager().getSelected();
        if (!bookLocale.isEmpty() && !bookLocale.equals(locale)) {
            bookLocale = locale;
            ClientPacketDistributor.sendToServer(new RequestBookPayload(locale));
        }
    }

    static void onDisconnect() {
        bookVersion++;
        bookLocale = "";
        book = QuestBook.empty();
        graph = new DependencyGraph(book);
        localProgress = new TeamQuestProgress(new UUID(0L, 0L));
        CLAIMED.clear();
        PINNED.clear();
        COOLDOWNS.clear();
        progressVersion++;
        QuestLabels.forget();
    }

    /** Opens the quest book, at a quest or chapter if {@code id} names one. */
    public static void openBook(String id) {
        if (book.settings().disableGui()) {
            return;
        }
        QuestBookScreen screen = new QuestBookScreen();
        Minecraft.getInstance().gui.setScreen(screen);
        if (!id.isEmpty()) {
            screen.open(id);
        }
    }

    // ---------------------------------------------------------------- progress

    public static TeamRegistry teams() {
        return TEAMS;
    }

    public static TeamQuestProgress progress() {
        return localProgress;
    }

    public static boolean isRewardClaimedLocally(String rewardId) {
        return CLAIMED.contains(rewardId);
    }

    /** Returns true if the reward is waiting for the player to click it. */
    static boolean isClaimable(QuestDefinition quest, QuestReward reward) {
        return localProgress.isQuestCompleted(quest.id()) && !CLAIMED.contains(reward.id())
                && quest.extras().rewardOptions(reward.id()).autoClaim() != AutoClaim.INVISIBLE
                && QuestProgressEngine.canGive(book, reward, GameItems::exists);
    }

    static boolean hasClaimableReward(QuestDefinition quest) {
        for (QuestReward reward : quest.rewards()) {
            if (isClaimable(quest, reward)) {
                return true;
            }
        }
        return false;
    }

    /** Seconds until a repeatable quest can be started again. */
    static long cooldownSeconds(String questId) {
        return Math.max(0L, Math.ceilDiv(COOLDOWNS.getOrDefault(questId, 0L) - System.currentTimeMillis(), 1000L));
    }

    public static Set<String> pinnedQuestIds() {
        return Collections.unmodifiableSet(PINNED);
    }

    public static boolean isPinned(String questId) {
        return PINNED.contains(questId);
    }

    public static void togglePin(String questId) {
        boolean pinned = PINNED.add(questId);
        if (!pinned) {
            PINNED.remove(questId);
        }
        ClientPacketDistributor.sendToServer(new PinQuestPayload(questId, pinned));
    }

    public static void onTeamDelta(TeamDelta delta) {
        TEAMS.applyDelta(delta);
    }

    public static void onProgressDelta(ProgressDelta delta, PlayerState state) {
        if (delta.fullSnapshot()) {
            localProgress = new TeamQuestProgress(delta.teamId());
            localProgress.setRewardsBlocked(state.rewardsBlocked());
            CLAIMED.clear();
            CLAIMED.addAll(state.claimed());
            PINNED.clear();
            PINNED.addAll(state.pinned());
            COOLDOWNS.clear();
            long now = System.currentTimeMillis();
            state.cooldowns().forEach((quest, seconds) -> COOLDOWNS.put(quest, now + seconds * 1000L));
        }
        delta.taskProgressUpdates().forEach(localProgress::setTaskProgress);
        delta.newlyCompletedQuests().forEach(localProgress::markQuestCompleted);

        Minecraft mc = Minecraft.getInstance();
        boolean own = mc.player != null && mc.player.getUUID().equals(delta.claimingPlayerId());
        for (String rewardId : delta.newlyClaimedRewards()) {
            QuestReward reward = book.reward(rewardId);
            if (own || reward != null && reward.teamReward()) {
                CLAIMED.add(rewardId);
            }
        }
        progressVersion++;
        delta.toastQuestIds().forEach(AshfallQuestsClientState::showCompleted);
    }

    /** @param id a quest, a task or a chapter */
    private static void showCompleted(String id) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        if (book.quest(id) != null) {
            QuestDefinition quest = book.quest(id);
            toast("toast.quest", QuestLabels.title(quest), QuestLabels.pictures(quest));
        } else if (book.task(id) != null) {
            toast("toast.task", QuestLabels.title(book.task(id)), QuestLabels.pictures(book.task(id)));
        } else {
            book.chapterById(id).ifPresent(chapter -> {
                Picture icon = Picture.of(chapter.icon());
                toast("toast.chapter", QuestText.format(chapter.title()),
                        List.of(icon == null ? Picture.of(Items.BOOK) : icon));
            });
        }
    }

    public static void onRewardNotice(ItemStack icon, Component text) {
        toast("toast.reward", text, List.of(new Picture.OfItem(icon)));
    }

    private static void toast(String header, Component text, List<Picture> icons) {
        Minecraft.getInstance().gui.toastManager().addToast(
                new QuestToast(Component.translatable("gui.ashfall_quests." + header), text, icons));
    }
}
