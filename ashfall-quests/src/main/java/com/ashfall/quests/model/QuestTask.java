package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Sealed hierarchy covering all 6 task types used in Ashfall Quests:
 * item, fluid, checkmark, advancement, dimension, and custom.
 */
public sealed interface QuestTask
        permits QuestTask.ItemTask,
                QuestTask.FluidTask,
                QuestTask.CheckmarkTask,
                QuestTask.AdvancementTask,
                QuestTask.DimensionTask,
                QuestTask.CustomTask {

    String id();

    String type();

    @Nullable
    String title();

    @Nullable
    QuestIcon icon();

    boolean optionalTask();

    boolean disableToast();

    /**
     * Target progress count required for this task to be considered complete.
     */
    long maxProgress();

    record ItemTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast,
            ItemMatcher matcher,
            long count,
            boolean consumeItems
    ) implements QuestTask {
        public ItemTask {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(matcher, "matcher");
            if (count < 1) {
                count = 1;
            }
        }

        @Override
        public String type() {
            return "item";
        }

        @Override
        public long maxProgress() {
            return count;
        }
    }

    record FluidTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast,
            String fluidId,
            long amount
    ) implements QuestTask {
        public FluidTask {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(fluidId, "fluidId");
            if (amount < 1) {
                amount = 1;
            }
        }

        @Override
        public String type() {
            return "fluid";
        }

        @Override
        public long maxProgress() {
            return amount;
        }
    }

    record CheckmarkTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast
    ) implements QuestTask {
        public CheckmarkTask {
            Objects.requireNonNull(id, "id");
        }

        @Override
        public String type() {
            return "checkmark";
        }

        @Override
        public long maxProgress() {
            return 1L;
        }
    }

    record AdvancementTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast,
            String advancementId,
            @Nullable String criterion
    ) implements QuestTask {
        public AdvancementTask {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(advancementId, "advancementId");
        }

        @Override
        public String type() {
            return "advancement";
        }

        @Override
        public long maxProgress() {
            return 1L;
        }
    }

    record DimensionTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast,
            String dimensionId
    ) implements QuestTask {
        public DimensionTask {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(dimensionId, "dimensionId");
        }

        @Override
        public String type() {
            return "dimension";
        }

        @Override
        public long maxProgress() {
            return 1L;
        }
    }

    record CustomTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast,
            String customKey,
            long maxProgress
    ) implements QuestTask {
        public CustomTask {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(customKey, "customKey");
            if (maxProgress < 1) {
                maxProgress = 1;
            }
        }

        @Override
        public String type() {
            return "custom";
        }
    }
}
