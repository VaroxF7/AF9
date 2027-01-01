package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Cross-chapter link node placed on a chapter canvas pointing to an existing quest.
 */
public record QuestLink(String id, String linkedQuestId, double x, double y, @Nullable String shape, double size) {
    public QuestLink {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(linkedQuestId, "linkedQuestId");
        if (size <= 0.0) {
            size = 1.0;
        }
    }

    public QuestLink(String id, String linkedQuestId, double x, double y) {
        this(id, linkedQuestId, x, y, null, 1.0);
    }
}
