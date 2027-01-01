package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Indexed, immutable root representation of the entire Ashfall Quest Book.
 * Provides O(1) lookups by chapter, quest, task, quest link, reward, and reward table IDs.
 */
public final class QuestBook {

    public static final int SCHEMA_VERSION = 1;

    private final int schemaVersion;
    private final String title;
    private final String defaultQuestShape;
    private final boolean defaultHideDependencyLines;
    private final String progressionMode;
    private final List<ChapterGroup> chapterGroups;
    private final List<ChapterDefinition> chapters;
    private final Map<String, ChapterDefinition> chaptersById;
    private final Map<String, ChapterDefinition> chaptersByFilename;
    private final Map<String, QuestDefinition> questsById;
    private final Map<String, ChapterDefinition> questOwnerChapter;
    private final Map<String, QuestTask> tasksById;
    private final Map<String, QuestDefinition> taskOwnerQuest;
    private final Map<String, QuestReward> rewardsById;
    private final Map<String, QuestDefinition> rewardOwnerQuest;
    private final Map<String, QuestLink> linksById;
    private final Map<String, RewardTable> rewardTablesById;
    private final Map<String, List<String>> idsByTag;
    private final BookSettings settings;

    public QuestBook(
            int schemaVersion,
            String title,
            String defaultQuestShape,
            boolean defaultHideDependencyLines,
            String progressionMode,
            List<ChapterGroup> chapterGroups,
            List<ChapterDefinition> chapters,
            Map<String, RewardTable> rewardTables
    ) {
        this(schemaVersion, title, defaultQuestShape, defaultHideDependencyLines, progressionMode, chapterGroups,
                chapters, rewardTables, Map.of(), BookSettings.DEFAULT);
    }

    public QuestBook(
            int schemaVersion,
            String title,
            String defaultQuestShape,
            boolean defaultHideDependencyLines,
            String progressionMode,
            List<ChapterGroup> chapterGroups,
            List<ChapterDefinition> chapters,
            Map<String, RewardTable> rewardTables,
            Map<String, List<String>> idsByTag,
            BookSettings settings
    ) {
        this.idsByTag = Map.copyOf(idsByTag);
        this.settings = settings;
        this.schemaVersion = schemaVersion > 0 ? schemaVersion : SCHEMA_VERSION;
        this.title = title == null ? "Ashfall Quest Book" : title;
        this.defaultQuestShape = defaultQuestShape == null ? "circle" : defaultQuestShape;
        this.defaultHideDependencyLines = defaultHideDependencyLines;
        this.progressionMode = progressionMode == null ? "flexible" : progressionMode;
        this.chapterGroups = chapterGroups == null ? List.of() : List.copyOf(chapterGroups);
        this.chapters = chapters == null ? List.of() : List.copyOf(chapters);

        Map<String, ChapterDefinition> chById = new LinkedHashMap<>();
        Map<String, ChapterDefinition> chByFile = new LinkedHashMap<>();
        Map<String, QuestDefinition> qById = new LinkedHashMap<>();
        Map<String, ChapterDefinition> qOwner = new LinkedHashMap<>();
        Map<String, QuestTask> tById = new LinkedHashMap<>();
        Map<String, QuestDefinition> tOwner = new LinkedHashMap<>();
        Map<String, QuestReward> rById = new LinkedHashMap<>();
        Map<String, QuestDefinition> rOwner = new LinkedHashMap<>();
        Map<String, QuestLink> lById = new LinkedHashMap<>();

        for (ChapterDefinition ch : this.chapters) {
            chById.put(ch.id(), ch);
            chByFile.put(ch.filename(), ch);
            for (QuestDefinition q : ch.quests()) {
                qById.put(q.id(), q);
                qOwner.put(q.id(), ch);
                for (QuestTask t : q.tasks()) {
                    tById.put(t.id(), t);
                    tOwner.put(t.id(), q);
                }
                for (QuestReward r : q.rewards()) {
                    rById.put(r.id(), r);
                    rOwner.put(r.id(), q);
                }
            }
            for (QuestLink l : ch.questLinks()) {
                lById.put(l.id(), l);
            }
        }

        this.chaptersById = Collections.unmodifiableMap(chById);
        this.chaptersByFilename = Collections.unmodifiableMap(chByFile);
        this.questsById = Collections.unmodifiableMap(qById);
        this.questOwnerChapter = Collections.unmodifiableMap(qOwner);
        this.tasksById = Collections.unmodifiableMap(tById);
        this.taskOwnerQuest = Collections.unmodifiableMap(tOwner);
        this.rewardsById = Collections.unmodifiableMap(rById);
        this.rewardOwnerQuest = Collections.unmodifiableMap(rOwner);
        this.linksById = Collections.unmodifiableMap(lById);
        this.rewardTablesById = rewardTables == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(rewardTables));
    }

    public static QuestBook empty() {
        return new QuestBook(SCHEMA_VERSION, "Ashfall Quest Book", "circle", false, "flexible",
                List.of(), List.of(), Map.of());
    }

    public BookSettings settings() {
        return settings;
    }

    /** Ids of all objects that carry a tag, without the leading '#'. */
    public List<String> idsWithTag(String tag) {
        return idsByTag.getOrDefault(tag, List.of());
    }

    public RewardOptions rewardOptions(String rewardId) {
        QuestDefinition owner = rewardOwnerQuest.get(rewardId);
        return owner == null ? RewardOptions.DEFAULT : owner.extras().rewardOptions(rewardId);
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public String title() {
        return title;
    }

    public String defaultQuestShape() {
        return defaultQuestShape;
    }

    public boolean defaultHideDependencyLines() {
        return defaultHideDependencyLines;
    }

    public String progressionMode() {
        return progressionMode;
    }

    public List<ChapterGroup> chapterGroups() {
        return chapterGroups;
    }

    public List<ChapterDefinition> chapters() {
        return chapters;
    }

    public Optional<ChapterDefinition> chapterById(String id) {
        return Optional.ofNullable(chaptersById.get(id));
    }

    public Optional<ChapterDefinition> chapterByFilename(String filename) {
        return Optional.ofNullable(chaptersByFilename.get(filename));
    }

    public Map<String, QuestDefinition> questsById() {
        return questsById;
    }

    @Nullable
    public QuestDefinition quest(String id) {
        return questsById.get(id);
    }

    @Nullable
    public ChapterDefinition ownerChapter(String questId) {
        return questOwnerChapter.get(questId);
    }

    public Map<String, QuestTask> tasksById() {
        return tasksById;
    }

    @Nullable
    public QuestTask task(String taskId) {
        return tasksById.get(taskId);
    }

    @Nullable
    public QuestDefinition ownerQuestForTask(String taskId) {
        return taskOwnerQuest.get(taskId);
    }

    public Map<String, QuestReward> rewardsById() {
        return rewardsById;
    }

    @Nullable
    public QuestReward reward(String rewardId) {
        return rewardsById.get(rewardId);
    }

    @Nullable
    public QuestDefinition ownerQuestForReward(String rewardId) {
        return rewardOwnerQuest.get(rewardId);
    }

    public Map<String, QuestLink> linksById() {
        return linksById;
    }

    @Nullable
    public QuestLink link(String linkId) {
        return linksById.get(linkId);
    }

    public Map<String, RewardTable> rewardTables() {
        return rewardTablesById;
    }

    @Nullable
    public RewardTable rewardTable(String tableId) {
        return rewardTablesById.get(tableId);
    }

    /**
     * Resolves a dependency ID (quest ID, quest_link ID, or task ID) to its owning QuestDefinition.
     */
    @Nullable
    public QuestDefinition resolveDependencyToQuest(String depId) {
        Objects.requireNonNull(depId, "depId");
        QuestDefinition direct = questsById.get(depId);
        if (direct != null) {
            return direct;
        }
        QuestLink link = linksById.get(depId);
        if (link != null) {
            return questsById.get(link.linkedQuestId());
        }
        return taskOwnerQuest.get(depId);
    }
}
