package com.ashfall.quests.model;

import java.util.List;
import java.util.Objects;

/**
 * Cross-chapter link node placed on a chapter canvas pointing to an existing quest.
 */
public record QuestLink(String id, String linkedQuestId, double x, double y) {
    public QuestLink {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(linkedQuestId, "linkedQuestId");
    }
}
