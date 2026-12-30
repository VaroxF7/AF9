package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Immutable definition of a single quest node in a chapter.
 */
public record QuestDefinition(
        String id,
        double x,
        double y,
        double size,
        @Nullable String shape,
        @Nullable String title,
        @Nullable String subtitle,
        List<String> description,
        @Nullable QuestIcon icon,
        double iconScale,
        List<String> dependencies,
        List<String> externalDependencies,
        int minRequiredDependencies,
        boolean optional,
        boolean invisible,
        boolean hideDependencyLines,
        boolean hideDependentLines,
        boolean hideDetailsUntilStartable,
        boolean hideUntilDepsVisible,
        boolean hideLockIcon,
        boolean disableToast,
        boolean canRepeat,
        int minWidth,
        @Nullable String progressionMode,
        List<QuestTask> tasks,
        List<QuestReward> rewards
) {
    public QuestDefinition {
        Objects.requireNonNull(id, "id");
        if (size <= 0.0) {
            size = 1.0;
        }
        if (iconScale <= 0.0) {
            iconScale = 1.0;
        }
        description = description == null ? List.of() : List.copyOf(description);
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        externalDependencies = externalDependencies == null ? List.of() : List.copyOf(externalDependencies);
        tasks = tasks == null ? List.of() : List.copyOf(tasks);
        rewards = rewards == null ? List.of() : List.copyOf(rewards);
        if (minRequiredDependencies < 0) {
            minRequiredDependencies = 0;
        }
        if (minWidth < 0) {
            minWidth = 0;
        }
    }

    /**
     * Resolves the display shape using the chapter's default when unset.
     */
    public String effectiveShape(String chapterDefaultShape) {
        return (shape != null && !shape.isEmpty()) ? shape : (chapterDefaultShape != null ? chapterDefaultShape : "circle");
    }

    /**
     * Resolves the primary icon for rendering on the quest graph canvas.
     */
    @Nullable
    public QuestIcon effectiveIcon() {
        if (icon != null) {
            return icon;
        }
        for (QuestTask task : tasks) {
            if (task.icon() != null) {
                return task.icon();
            }
            if (task instanceof QuestTask.ItemTask itemTask) {
                String primary = itemTask.matcher().primaryItemId();
                if (primary != null) {
                    return new QuestIcon.ItemIcon(primary);
                }
            }
        }
        return null;
    }

    public String displayTitle() {
        if (title != null && !title.isBlank()) {
            return title;
        }
        for (QuestTask task : tasks) {
            if (task.title() != null && !task.title().isBlank()) {
                return task.title();
            }
            if (task instanceof QuestTask.ItemTask itemTask) {
                String primary = itemTask.matcher().primaryItemId();
                if (primary != null) {
                    return primary;
                }
            } else if (task instanceof QuestTask.FluidTask fluidTask) {
                return fluidTask.fluidId();
            }
        }
        return id;
    }
}
