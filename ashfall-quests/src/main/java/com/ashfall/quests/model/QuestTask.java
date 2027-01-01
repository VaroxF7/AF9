package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * All task types: item, fluid, checkmark, advancement, dimension and custom have a record of their own,
 * the tasks that only compare the player or the world with a value share {@link WorldTask}.
 */
public sealed interface QuestTask
        permits QuestTask.ItemTask,
                QuestTask.FluidTask,
                QuestTask.CheckmarkTask,
                QuestTask.AdvancementTask,
                QuestTask.DimensionTask,
                QuestTask.CustomTask,
                QuestTask.WorldTask {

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
            boolean consumeItems,
            boolean onlyFromCrafting,
            boolean taskScreenOnly
    ) implements QuestTask {
        public ItemTask(String id, @Nullable String title, @Nullable QuestIcon icon, boolean optionalTask,
                        boolean disableToast, ItemMatcher matcher, long count, boolean consumeItems) {
            this(id, title, icon, optionalTask, disableToast, matcher, count, consumeItems, false, false);
        }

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

    /**
     * A task that compares the player or the world with a value.
     *
     * @param target what has to be reached: an id, a tag with a leading '#', or empty
     * @param value  how much of it
     * @param data   the remaining fields of the quest file, such as {@code position} of a location
     */
    record WorldTask(
            String id,
            @Nullable String title,
            @Nullable QuestIcon icon,
            boolean optionalTask,
            boolean disableToast,
            Kind kind,
            String target,
            long value,
            Map<String, Object> data
    ) implements QuestTask {

        public enum Kind {
            ENERGY("forge_energy"),
            XP("xp"),
            KILL("kill"),
            STAT("stat"),
            BIOME("biome"),
            STRUCTURE("structure"),
            LOCATION("location"),
            OBSERVATION("observation"),
            STAGE("gamestage"),
            /** A task type of another mod. It can only be completed with a command. */
            UNKNOWN("unknown");

            private final String typeName;

            Kind(String typeName) {
                this.typeName = typeName;
            }

            public String typeName() {
                return typeName;
            }

            public static Kind byTypeName(String type) {
                return switch (type) {
                    case "forge_energy", "energy", "tech_reborn_energy", "fabric_energy" -> ENERGY;
                    case "xp" -> XP;
                    case "kill" -> KILL;
                    case "stat" -> STAT;
                    case "biome" -> BIOME;
                    case "structure" -> STRUCTURE;
                    case "location" -> LOCATION;
                    case "observation" -> OBSERVATION;
                    case "gamestage", "stage" -> STAGE;
                    default -> UNKNOWN;
                };
            }
        }

        public WorldTask {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(kind, "kind");
            target = target == null ? "" : target;
            value = Math.max(1L, value);
            data = data == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(data));
        }

        @Override
        public String type() {
            return kind == Kind.UNKNOWN ? RawData.string(data, "type", "unknown") : kind.typeName();
        }

        @Override
        public long maxProgress() {
            return value;
        }

        /** Builds the task from the fields of a quest file. */
        public static WorldTask fromMap(String id, @Nullable String title, @Nullable QuestIcon icon,
                                        boolean optional, boolean disableToast, Map<String, Object> raw) {
            Kind kind = Kind.byTypeName(RawData.string(raw, "type", ""));
            String target = switch (kind) {
                case KILL -> {
                    String tag = RawData.string(raw, "entity_type_tag", "");
                    yield tag.isEmpty() ? RawData.string(raw, "entity", "minecraft:zombie")
                            : tag.startsWith("#") ? tag : "#" + tag;
                }
                case STAT -> RawData.string(raw, "stat", "minecraft:mob_kills");
                case BIOME -> RawData.string(raw, "biome", "minecraft:plains");
                case STRUCTURE -> RawData.string(raw, "structure", "minecraft:mineshaft");
                case LOCATION -> RawData.string(raw, "dimension", "minecraft:overworld");
                case OBSERVATION -> RawData.string(raw, "to_observe", "");
                case STAGE -> RawData.string(raw, "stage", "");
                case XP -> RawData.bool(raw, "points", false) ? "points" : "levels";
                case ENERGY, UNKNOWN -> "";
            };
            long value = switch (kind) {
                case ENERGY -> RawData.integer(raw, "value", 1000);
                case KILL -> RawData.integer(raw, "value", 100);
                case XP, STAT -> RawData.integer(raw, "value", 1);
                default -> 1L;
            };
            return new WorldTask(id, title, icon, optional, disableToast, kind, target, value, raw);
        }
    }
}
