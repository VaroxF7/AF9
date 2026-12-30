package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.engine.ProgressDelta;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestBookJsonCodec;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.team.TeamDelta;
import com.ashfall.quests.team.TeamRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Client-side replicated cache of the {@link QuestBook}, {@link TeamRegistry}, active team's
 * {@link TeamQuestProgress}, and locally pinned quests for the HUD tracker.
 */
public final class AshfallQuestsClientState {

    private static volatile QuestBook book = QuestBook.empty();
    private static volatile DependencyGraph graph = new DependencyGraph(book);
    private static final TeamRegistry TEAMS = new TeamRegistry();
    private static volatile TeamQuestProgress localProgress = new TeamQuestProgress(new UUID(0L, 0L));
    private static final Set<String> CLAIMED_BY_LOCAL_PLAYER = new LinkedHashSet<>();
    private static final Set<String> PINNED_QUEST_IDS = new LinkedHashSet<>();

    private AshfallQuestsClientState() {
    }

    public static void ensureBookLoaded() {
        if (!book.chapters().isEmpty()) {
            return;
        }
        reloadBookFromConfig();
    }

    public static void reloadBookFromConfig() {
        Path dir = FMLPaths.CONFIGDIR.get().resolve(AshfallQuests.MOD_ID);
        try {
            QuestBook loaded = QuestBookJsonCodec.loadFromDirectory(dir);
            book = loaded;
            graph = new DependencyGraph(loaded);
        } catch (IOException e) {
            AshfallQuests.LOGGER.warn("Could not load client quest book from {}: {}", dir, e.getMessage());
        }
    }

    public static QuestBook book() {
        ensureBookLoaded();
        return book;
    }

    public static DependencyGraph graph() {
        ensureBookLoaded();
        return graph;
    }

    public static TeamRegistry teams() {
        return TEAMS;
    }

    public static TeamQuestProgress progress() {
        return localProgress;
    }

    public static boolean isRewardClaimedLocally(String rewardId) {
        synchronized (CLAIMED_BY_LOCAL_PLAYER) {
            return CLAIMED_BY_LOCAL_PLAYER.contains(rewardId);
        }
    }

    public static Set<String> pinnedQuestIds() {
        synchronized (PINNED_QUEST_IDS) {
            return Collections.unmodifiableSet(new LinkedHashSet<>(PINNED_QUEST_IDS));
        }
    }

    public static boolean togglePin(String questId) {
        synchronized (PINNED_QUEST_IDS) {
            if (!PINNED_QUEST_IDS.remove(questId)) {
                PINNED_QUEST_IDS.add(questId);
                return true;
            }
            return false;
        }
    }

    public static boolean isPinned(String questId) {
        synchronized (PINNED_QUEST_IDS) {
            return PINNED_QUEST_IDS.contains(questId);
        }
    }

    public static void onTeamDelta(TeamDelta delta) {
        TEAMS.applyDelta(delta);
    }

    public static void onProgressDelta(ProgressDelta delta, Set<String> claimedSnapshot) {
        if (delta.fullSnapshot() || !localProgress.teamId().equals(delta.teamId())) {
            localProgress = new TeamQuestProgress(delta.teamId());
            synchronized (CLAIMED_BY_LOCAL_PLAYER) {
                CLAIMED_BY_LOCAL_PLAYER.clear();
                CLAIMED_BY_LOCAL_PLAYER.addAll(claimedSnapshot);
            }
        }
        for (Map.Entry<String, Long> e : delta.taskProgressUpdates().entrySet()) {
            localProgress.setTaskProgress(e.getKey(), e.getValue());
        }
        for (Map.Entry<String, Long> e : delta.newlyCompletedQuests().entrySet()) {
            localProgress.markQuestCompleted(e.getKey(), e.getValue());
        }
        Minecraft mc = Minecraft.getInstance();
        UUID localUuid = mc.player != null ? mc.player.getUUID() : null;
        if (!delta.newlyClaimedRewards().isEmpty()
                && (delta.claimingPlayerId() == null || delta.claimingPlayerId().equals(localUuid))) {
            synchronized (CLAIMED_BY_LOCAL_PLAYER) {
                CLAIMED_BY_LOCAL_PLAYER.addAll(delta.newlyClaimedRewards());
            }
        }

        // Dispatch completion toasts
        if (!delta.toastQuestIds().isEmpty() && mc.gui != null && mc.gui.toastManager() != null) {
            QuestBook b = book();
            for (String qid : delta.toastQuestIds()) {
                QuestDefinition q = b.quest(qid);
                if (q != null && !q.disableToast()) {
                    mc.gui.toastManager().addToast(new QuestToast(q));
                }
            }
        }
    }

    /**
     * Resolves {@code {translation.key}} syntax to localized text via Minecraft's {@link I18n}.
     */
    public static String resolveText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (raw.startsWith("{") && raw.endsWith("}") && raw.length() > 2) {
            String key = raw.substring(1, raw.length() - 1);
            if (Language.getInstance().has(key)) {
                return I18n.get(key);
            }
            return key;
        }
        return raw;
    }
}
