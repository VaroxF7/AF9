package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Sealed hierarchy covering all 4 reward types used in Ashfall Quests:
 * item, xp (including xp_levels), loot, and random.
 */
public sealed interface QuestReward
        permits QuestReward.ItemReward,
                QuestReward.XpReward,
                QuestReward.LootReward,
                QuestReward.RandomReward {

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
}
