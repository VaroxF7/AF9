package com.ashfall.quests.engine;

import com.ashfall.quests.AshfallQuests;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * World-level {@link SavedData} persisting team-shared quest progress and per-player claimed rewards.
 */
public final class QuestProgressSavedData extends SavedData {

    private record TeamProgressRecord(
            String teamId,
            Map<String, Long> taskProgress,
            Map<String, Long> completedQuests,
            Map<String, List<String>> playerClaimedRewards,
            List<String> teamClaimedRewards,
            Map<String, Long> cooldowns,
            Map<String, List<String>> pinnedQuests,
            boolean rewardsBlocked
    ) {
        static final Codec<TeamProgressRecord> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.STRING.fieldOf("team_id").forGetter(TeamProgressRecord::teamId),
                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("tasks", Map.of())
                        .forGetter(TeamProgressRecord::taskProgress),
                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("completed_quests", Map.of())
                        .forGetter(TeamProgressRecord::completedQuests),
                Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf()).optionalFieldOf("player_claims", Map.of())
                        .forGetter(TeamProgressRecord::playerClaimedRewards),
                Codec.STRING.listOf().optionalFieldOf("team_claims", List.of())
                        .forGetter(TeamProgressRecord::teamClaimedRewards),
                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("cooldowns", Map.of())
                        .forGetter(TeamProgressRecord::cooldowns),
                Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf()).optionalFieldOf("pinned_quests", Map.of())
                        .forGetter(TeamProgressRecord::pinnedQuests),
                Codec.BOOL.optionalFieldOf("rewards_blocked", false)
                        .forGetter(TeamProgressRecord::rewardsBlocked)
        ).apply(inst, TeamProgressRecord::new));
    }

    public static final Codec<QuestProgressSavedData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            TeamProgressRecord.CODEC.listOf().optionalFieldOf("teams", List.of())
                    .forGetter(QuestProgressSavedData::encodeRecords)
    ).apply(inst, QuestProgressSavedData::fromRecords));

    public static final SavedDataType<QuestProgressSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "progress"),
            QuestProgressSavedData::new,
            CODEC
    );

    private final List<TeamQuestProgress> loadedTeams = new ArrayList<>();
    private QuestProgressEngine boundEngine;

    public QuestProgressSavedData() {
    }

    private static QuestProgressSavedData fromRecords(List<TeamProgressRecord> records) {
        QuestProgressSavedData data = new QuestProgressSavedData();
        for (TeamProgressRecord rec : records) {
            try {
                UUID teamId = UUID.fromString(rec.teamId());
                TeamQuestProgress progress = new TeamQuestProgress(teamId);
                rec.taskProgress().forEach(progress::setTaskProgress);
                rec.completedQuests().forEach(progress::markQuestCompleted);
                forEachPlayer(rec.playerClaimedRewards(),
                        (player, rewardId) -> progress.markRewardClaimed(player, rewardId, false));
                forEachPlayer(rec.pinnedQuests(), (player, questId) -> progress.setPinned(player, questId, true));
                rec.cooldowns().forEach(progress::setCooldownUntil);
                progress.setRewardsBlocked(rec.rewardsBlocked());
                for (String rid : rec.teamClaimedRewards()) {
                    progress.markRewardClaimed(teamId, rid, true);
                }
                data.loadedTeams.add(progress);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return data;
    }

    private static void forEachPlayer(Map<String, List<String>> idsByPlayer, BiConsumer<UUID, String> action) {
        idsByPlayer.forEach((rawPlayer, ids) -> {
            try {
                UUID player = UUID.fromString(rawPlayer);
                ids.forEach(id -> action.accept(player, id));
            } catch (IllegalArgumentException ignored) {
            }
        });
    }

    private static Map<String, List<String>> encodePlayers(Map<UUID, Set<String>> idsByPlayer) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        idsByPlayer.forEach((player, ids) -> {
            if (!ids.isEmpty()) {
                out.put(player.toString(), new ArrayList<>(ids));
            }
        });
        return out;
    }

    private List<TeamProgressRecord> encodeRecords() {
        Iterable<TeamQuestProgress> source = boundEngine != null
                ? boundEngine.allTeamProgress().values()
                : loadedTeams;
        List<TeamProgressRecord> out = new ArrayList<>();
        for (TeamQuestProgress p : source) {
            out.add(new TeamProgressRecord(
                    p.teamId().toString(),
                    new LinkedHashMap<>(p.allTaskProgress()),
                    new LinkedHashMap<>(p.allCompletedQuests()),
                    encodePlayers(p.allPlayerClaimedRewards()),
                    new ArrayList<>(p.allTeamClaimedRewards()),
                    new LinkedHashMap<>(p.allCooldowns()),
                    encodePlayers(p.allPinnedQuests()),
                    p.rewardsBlocked()
            ));
        }
        return out;
    }

    public void bind(QuestProgressEngine engine) {
        this.boundEngine = engine;
        if (!loadedTeams.isEmpty()) {
            engine.loadProgress(loadedTeams);
        }
        engine.addDeltaListener(delta -> this.setDirty());
    }

    public static QuestProgressSavedData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(TYPE);
    }
}
