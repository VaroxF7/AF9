package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Immutable definition of a quest chapter containing quests, quest links, and decorative images.
 */
public record ChapterDefinition(
        String id,
        String filename,
        String groupId,
        int orderIndex,
        String title,
        List<String> subtitle,
        @Nullable QuestIcon icon,
        String defaultQuestShape,
        boolean defaultHideDependencyLines,
        String progressionMode,
        List<QuestDefinition> quests,
        List<QuestLink> questLinks,
        List<ChapterImage> images,
        boolean alwaysInvisible,
        @Nullable String autofocusId,
        boolean disableToast
) {
    public ChapterDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(filename, "filename");
        groupId = groupId == null ? "" : groupId;
        title = title == null ? filename : title;
        subtitle = subtitle == null ? List.of() : List.copyOf(subtitle);
        defaultQuestShape = (defaultQuestShape == null || defaultQuestShape.isEmpty()) ? "circle" : defaultQuestShape;
        progressionMode = (progressionMode == null || progressionMode.isEmpty()) ? "flexible" : progressionMode;
        quests = quests == null ? List.of() : List.copyOf(quests);
        questLinks = questLinks == null ? List.of() : List.copyOf(questLinks);
        images = images == null ? List.of() : List.copyOf(images);
    }

    public ChapterDefinition(
            String id, String filename, String groupId, int orderIndex, String title, List<String> subtitle,
            @Nullable QuestIcon icon, String defaultQuestShape, boolean defaultHideDependencyLines,
            String progressionMode, List<QuestDefinition> quests, List<QuestLink> questLinks, List<ChapterImage> images
    ) {
        this(id, filename, groupId, orderIndex, title, subtitle, icon, defaultQuestShape, defaultHideDependencyLines,
                progressionMode, quests, questLinks, images, false, null, false);
    }
}
