package com.ashfall.quests.model;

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
        boolean placeholder
) {
    public RewardTable {
        Objects.requireNonNull(id, "id");
        filename = filename == null ? id : filename;
        title = title == null ? id : title;
        if (lootSize < 1) {
            lootSize = 1;
        }
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public record Entry(
            double weight,
            String itemId,
            int count,
            int randomBonus,
            Map<String, Object> components
    ) {
        public Entry {
            Objects.requireNonNull(itemId, "itemId");
            if (weight <= 0.0) {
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
     * Rolls {@code lootSize} weighted entries from this table (or returns an empty list if placeholder/empty).
     */
    public List<Entry> roll(Random random, int rolls) {
        if (entries.isEmpty() || rolls <= 0) {
            return List.of();
        }
        double totalWeight = 0.0;
        for (Entry e : entries) {
            totalWeight += e.weight();
        }
        if (totalWeight <= 0.0) {
            return List.of();
        }
        List<Entry> picked = new ArrayList<>(rolls);
        for (int i = 0; i < rolls; i++) {
            double r = random.nextDouble() * totalWeight;
            double acc = 0.0;
            Entry chosen = entries.getLast();
            for (Entry e : entries) {
                acc += e.weight();
                if (r < acc) {
                    chosen = e;
                    break;
                }
            }
            picked.add(chosen);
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
