package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * All reward types: item, xp (including xp_levels), the four that draw from a {@link RewardTable}
 * (loot, random, choice, all_table), and {@link ActionReward} for everything that is done to the player
 * instead of given to them.
 */
public sealed interface QuestReward
        permits QuestReward.ItemReward,
                QuestReward.XpReward,
                QuestReward.LootReward,
                QuestReward.RandomReward,
                QuestReward.ChoiceReward,
                QuestReward.AllTableReward,
                QuestReward.ActionReward {

    String id();

    String type();

    @Nullable
    String title();

    boolean excludeFromClaimAll();

    boolean teamReward();

    record ItemReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            String itemId,
            Map<String, Object> components,
            int count,
            int randomBonus
    ) implements QuestReward {
        public ItemReward {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(itemId, "itemId");
            components = components == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(components));
            if (count < 1) {
                count = 1;
            }
            if (randomBonus < 0) {
                randomBonus = 0;
            }
        }

        @Override
        public String type() {
            return "item";
        }
    }

    record XpReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            int xp,
            int xpLevels
    ) implements QuestReward {
        public XpReward {
            Objects.requireNonNull(id, "id");
            if (xp < 0) {
                xp = 0;
            }
            if (xpLevels < 0) {
                xpLevels = 0;
            }
        }

        @Override
        public String type() {
            return "xp";
        }
    }

    record LootReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            String tableId
    ) implements QuestReward {
        public LootReward {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(tableId, "tableId");
        }

        @Override
        public String type() {
            return "loot";
        }
    }

    record RandomReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            String tableId
    ) implements QuestReward {
        public RandomReward {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(tableId, "tableId");
        }

        @Override
        public String type() {
            return "random";
        }
    }

    /** The player picks one entry of the table. */
    record ChoiceReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            String tableId
    ) implements QuestReward {
        public ChoiceReward {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(tableId, "tableId");
        }

        @Override
        public String type() {
            return "choice";
        }
    }

    /** Gives every entry of the table. */
    record AllTableReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            String tableId
    ) implements QuestReward {
        public AllTableReward {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(tableId, "tableId");
        }

        @Override
        public String type() {
            return "all_table";
        }
    }

    /**
     * Does something to the player: {@code command}, {@code gamestage}, {@code advancement}, {@code toast},
     * or a type of another mod, which does nothing.
     *
     * @param data all fields of the quest file
     */
    record ActionReward(
            String id,
            @Nullable String title,
            boolean excludeFromClaimAll,
            boolean teamReward,
            String type,
            Map<String, Object> data
    ) implements QuestReward {
        public ActionReward {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(type, "type");
            data = data == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(data));
        }
    }
}
