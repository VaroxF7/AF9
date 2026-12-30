package com.ashfall.quests.model;

import java.util.Objects;

/**
 * Logical sidebar grouping for quest chapters.
 */
public record ChapterGroup(String id, String title, int orderIndex) {
    public ChapterGroup {
        Objects.requireNonNull(id, "id");
        title = title == null ? id : title;
    }
}
