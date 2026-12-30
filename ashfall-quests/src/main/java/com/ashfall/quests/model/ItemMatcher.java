package com.ashfall.quests.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Native Ashfall item matcher replacing legacy FTB Item Filters (exact item, tag, id_regex, or, and, mod).
 */
public sealed interface ItemMatcher
        permits ItemMatcher.ExactItem,
                ItemMatcher.TagMatcher,
                ItemMatcher.IdRegexMatcher,
                ItemMatcher.OrMatcher,
                ItemMatcher.AndMatcher,
                ItemMatcher.ModMatcher {

    String kind();

    /**
     * Evaluates whether a candidate item matches this matcher.
     *
     * @param itemId     canonical resource ID (e.g. "gtceu:lv_machine_hull")
     * @param itemTags   set of tag IDs (without leading '#') present on the item
     * @param components optional key/value component map for strict NBT/component matching
     */
    boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components);

    default boolean matches(String itemId, Set<String> itemTags) {
        return matches(itemId, itemTags, Map.of());
    }

    /**
     * Returns a representative item ID suitable for icon fallback or JEI/EMI lookup, if deterministic.
     */
    default String primaryItemId() {
        return null;
    }

    record ExactItem(String itemId, Map<String, Object> components, Map<String, Object> forgeCaps)
            implements ItemMatcher {
        public ExactItem {
            Objects.requireNonNull(itemId, "itemId");
            components = components == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(components));
            forgeCaps = forgeCaps == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(forgeCaps));
        }

        public ExactItem(String itemId) {
            this(itemId, Map.of(), Map.of());
        }

        @Override
        public String kind() {
            return "item";
        }

        @Override
        public boolean matches(String candidateId, Set<String> itemTags, Map<String, Object> candidateComponents) {
            if (!itemId.equals(candidateId)) {
                return false;
            }
            if (components.isEmpty()) {
                return true;
            }
            if (candidateComponents == null) {
                return false;
            }
            return containsAllSubset(candidateComponents, components);
        }

        @Override
        public String primaryItemId() {
            return itemId;
        }
    }

    record TagMatcher(String tag) implements ItemMatcher {
        public TagMatcher {
            Objects.requireNonNull(tag, "tag");
            if (tag.startsWith("#")) {
                tag = tag.substring(1);
            }
        }

        @Override
        public String kind() {
            return "tag";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            return itemTags != null && itemTags.contains(tag);
        }
    }

    final class IdRegexMatcher implements ItemMatcher {
        private final String patternString;
        private final Pattern compiled;

        public IdRegexMatcher(String patternString) {
            this.patternString = Objects.requireNonNull(patternString, "patternString");
            this.compiled = Pattern.compile(patternString);
        }

        public String pattern() {
            return patternString;
        }

        @Override
        public String kind() {
            return "id_regex";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            return itemId != null && compiled.matcher(itemId).find();
        }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof IdRegexMatcher that && patternString.equals(that.patternString));
        }

        @Override
        public int hashCode() {
            return patternString.hashCode();
        }

        @Override
        public String toString() {
            return "IdRegexMatcher[pattern=" + patternString + "]";
        }
    }

    record OrMatcher(List<ItemMatcher> matchers) implements ItemMatcher {
        public OrMatcher {
            matchers = List.copyOf(Objects.requireNonNull(matchers, "matchers"));
        }

        @Override
        public String kind() {
            return "or";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            for (ItemMatcher m : matchers) {
                if (m.matches(itemId, itemTags, components)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String primaryItemId() {
            for (ItemMatcher m : matchers) {
                String id = m.primaryItemId();
                if (id != null) {
                    return id;
                }
            }
            return null;
        }
    }

    record AndMatcher(List<ItemMatcher> matchers) implements ItemMatcher {
        public AndMatcher {
            matchers = List.copyOf(Objects.requireNonNull(matchers, "matchers"));
        }

        @Override
        public String kind() {
            return "and";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            if (matchers.isEmpty()) {
                return false;
            }
            for (ItemMatcher m : matchers) {
                if (!m.matches(itemId, itemTags, components)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public String primaryItemId() {
            return matchers.isEmpty() ? null : matchers.getFirst().primaryItemId();
        }
    }

    record ModMatcher(String modId) implements ItemMatcher {
        public ModMatcher {
            Objects.requireNonNull(modId, "modId");
        }

        @Override
        public String kind() {
            return "mod";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            if (itemId == null) {
                return false;
            }
            int colon = itemId.indexOf(':');
            return colon > 0 && itemId.substring(0, colon).equals(modId);
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean containsAllSubset(Map<String, Object> actual, Map<String, Object> required) {
        for (Map.Entry<String, Object> entry : required.entrySet()) {
            Object reqVal = entry.getValue();
            if (!actual.containsKey(entry.getKey())) {
                return false;
            }
            Object actVal = actual.get(entry.getKey());
            if (reqVal instanceof Map<?, ?> reqMap && actVal instanceof Map<?, ?> actMap) {
                if (!containsAllSubset((Map<String, Object>) actMap, (Map<String, Object>) reqMap)) {
                    return false;
                }
            } else if (reqVal instanceof Number reqNum && actVal instanceof Number actNum) {
                if (Double.compare(reqNum.doubleValue(), actNum.doubleValue()) != 0) {
                    return false;
                }
            } else if (!Objects.equals(reqVal, actVal)) {
                return false;
            }
        }
        return true;
    }
}
