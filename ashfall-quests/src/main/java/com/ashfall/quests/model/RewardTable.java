package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * Weighted reward table backing both {@code loot} and {@code random} quest rewards.
 */
public record RewardTable(
        String id,
        String filename,
        String title,
        int lootSize,
        boolean hideTooltip,
        boolean useTitle,
        List<Entry> entries,
        boolean placeholder,
        double emptyWeight,
        @Nullable QuestIcon icon
) {
    public RewardTable {
        Objects.requireNonNull(id, "id");
        filename = filename == null ? id : filename;
        title = title == null ? id : title;
        if (lootSize < 1) {
            lootSize = 1;
        }
        entries = entries == null ? List.of() : List.copyOf(entries);
        emptyWeight = Math.max(0.0, emptyWeight);
    }

    public RewardTable(String id, String filename, String title, int lootSize, boolean hideTooltip, boolean useTitle,
                       List<Entry> entries, boolean placeholder) {
        this(id, filename, title, lootSize, hideTooltip, useTitle, entries, placeholder, 0.0, null);
    }

    public RewardTable withEntries(List<Entry> others) {
        return new RewardTable(id, filename, title, lootSize, hideTooltip, useTitle, others, placeholder,
                emptyWeight, icon);
    }

    /**
     * @param weight chance compared with the other entries; 0 means the entry is given on every draw
     * @param reward the full reward if the entry is not a plain item, else null
     */
    public record Entry(
            double weight,
            String itemId,
            int count,
            int randomBonus,
            Map<String, Object> components,
            @Nullable QuestReward reward
    ) {
        public Entry(double weight, String itemId, int count, int randomBonus, Map<String, Object> components) {
            this(weight, itemId, count, randomBonus, components, null);
        }

        public Entry {
            Objects.requireNonNull(itemId, "itemId");
            if (weight < 0.0 || Double.isNaN(weight)) {
                weight = 1.0;
            }
            if (count < 1) {
                count = 1;
            }
            if (randomBonus < 0) {
                randomBonus = 0;
            }
            components = components == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(components));
        }

        public int rollCount(Random random) {
            return randomBonus <= 0 ? count : count + random.nextInt(randomBonus + 1);
        }
    }

    /**
     * Draws {@code rolls} weighted entries. Entries with weight 0 are added once; the empty weight draws nothing.
     */
    public List<Entry> roll(Random random, int rolls) {
        if (entries.isEmpty() || rolls <= 0) {
            return List.of();
        }
        List<Entry> picked = new ArrayList<>(rolls);
        double totalWeight = emptyWeight;
        for (Entry e : entries) {
            if (e.weight() == 0.0) {
                picked.add(e);
            }
            totalWeight += e.weight();
        }
        if (totalWeight <= 0.0) {
            return picked;
        }
        for (int i = 0; i < rolls; i++) {
            double r = random.nextDouble() * totalWeight - emptyWeight;
            if (r < 0.0) {
                continue;
            }
            Entry chosen = null;
            for (Entry e : entries) {
                if (e.weight() == 0.0) {
                    continue;
                }
                chosen = e;
                r -= e.weight();
                if (r < 0.0) {
                    break;
                }
            }
            if (chosen != null) {
                picked.add(chosen);
            }
        }
        return picked;
    }

    public List<Entry> rollLoot(Random random) {
        return roll(random, lootSize);
    }

    public List<Entry> rollSingle(Random random) {
        return roll(random, 1);
    }
}
