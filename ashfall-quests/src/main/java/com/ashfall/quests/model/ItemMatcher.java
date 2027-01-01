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
                ItemMatcher.ModMatcher,
                ItemMatcher.NotMatcher,
                ItemMatcher.OneOfMatcher,
                ItemMatcher.BlockMatcher,
                ItemMatcher.DataMatcher,
                ItemMatcher.UnknownMatcher {

    /** Tag given to every item that places a block, so that {@link BlockMatcher} needs no game classes. */
    String BLOCK_MARKER = "ashfall_quests:is_block";

    /** Items in this tag are compared with their data even if the task does not ask for it. */
    String CHECK_DATA_TAG = "ftbquests:check_nbt";

    /** How the data of an item (its components, NBT in old files) is compared. */
    enum DataMatch {
        /** Not compared, unless the item has the tag {@link #CHECK_DATA_TAG}. */
        AUTO,
        NONE,
        /** The item needs the listed data and may have more. */
        FUZZY,
        /** The item needs exactly the listed data. */
        STRICT
    }

    /**
     * Turns the item data of a quest file into the form in which the game reports the data of real items.
     * The game side replaces this at start; without the game the data is used as it is.
     */
    interface DataNormalizer {
        Map<String, Object> normalize(String itemId, Map<String, Object> components);

        /** The present id of an item that had a different one in the version the quest file was written for. */
        default String currentId(String itemId) {
            return itemId;
        }
    }

    final class DataNormalizers {
        private static volatile DataNormalizer active = (id, data) -> data;

        private DataNormalizers() {
        }

        public static void use(DataNormalizer normalizer) {
            active = Objects.requireNonNull(normalizer, "normalizer");
        }

        static String currentId(String itemId) {
            return active.currentId(itemId);
        }
    }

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

    record ExactItem(String itemId, Map<String, Object> components, Map<String, Object> forgeCaps, DataMatch dataMatch)
            implements ItemMatcher {
        public ExactItem {
            Objects.requireNonNull(itemId, "itemId");
            components = components == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(components));
            forgeCaps = forgeCaps == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(forgeCaps));
        }

        public ExactItem(String itemId, Map<String, Object> components, Map<String, Object> forgeCaps) {
            this(itemId, components, forgeCaps, DataMatch.FUZZY);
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
            DataMatch mode = dataMatch != DataMatch.AUTO ? dataMatch
                    : itemTags != null && itemTags.contains(CHECK_DATA_TAG) ? DataMatch.STRICT : DataMatch.NONE;
            if (mode == DataMatch.NONE || mode == DataMatch.FUZZY && components.isEmpty()) {
                return true;
            }
            return hasData(itemId, candidateComponents, components, mode == DataMatch.STRICT);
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
            return itemTags != null && names().stream().anyMatch(itemTags::contains);
        }

        /**
         * The tag and, for the tags Forge had up to Minecraft 1.20, the names under which mods share them since:
         * {@code forge:ingots/iron} is {@code c:ingots/iron} now, {@code forge:cobblestone} is {@code c:cobblestones}.
         */
        public List<String> names() {
            if (!tag.startsWith("forge:")) {
                return List.of(tag);
            }
            String common = "c:" + tag.substring("forge:".length());
            return List.of(tag, common, common + "s");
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
            for (ItemMatcher m : matchers) {
                if (m.primaryItemId() != null) {
                    return m.primaryItemId();
                }
            }
            return null;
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

    /** Matches what none of its parts matches. */
    record NotMatcher(List<ItemMatcher> matchers) implements ItemMatcher {
        public NotMatcher {
            matchers = List.copyOf(Objects.requireNonNull(matchers, "matchers"));
        }

        @Override
        public String kind() {
            return "not";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            return matchers.stream().noneMatch(m -> m.matches(itemId, itemTags, components));
        }
    }

    /** Matches what exactly one of its parts matches. */
    record OneOfMatcher(List<ItemMatcher> matchers) implements ItemMatcher {
        public OneOfMatcher {
            matchers = List.copyOf(Objects.requireNonNull(matchers, "matchers"));
        }

        @Override
        public String kind() {
            return "only_one";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            return matchers.stream().filter(m -> m.matches(itemId, itemTags, components)).count() == 1;
        }
    }

    /** Matches every item that places a block. */
    record BlockMatcher() implements ItemMatcher {
        @Override
        public String kind() {
            return "block";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            return itemTags != null && itemTags.contains(BLOCK_MARKER);
        }
    }

    /** Matches every item that has the listed data, whatever item it is; with {@code strict} it has nothing else. */
    record DataMatcher(Map<String, Object> components, boolean strict) implements ItemMatcher {
        public DataMatcher {
            components = Collections.unmodifiableMap(new LinkedHashMap<>(components));
        }

        @Override
        public String kind() {
            return "data";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> actual) {
            return hasData(itemId, actual, components, strict);
        }
    }

    /** A filter this mod does not know. It matches nothing, so that no quest completes by accident. */
    record UnknownMatcher(String description) implements ItemMatcher {
        @Override
        public String kind() {
            return "unknown";
        }

        @Override
        public boolean matches(String itemId, Set<String> itemTags, Map<String, Object> components) {
            return false;
        }
    }

    private static boolean hasData(String itemId, Map<String, Object> actual, Map<String, Object> wanted,
                                   boolean strict) {
        Map<String, Object> has = actual == null ? Map.of() : actual;
        if (has.isEmpty() || wanted.isEmpty()) {
            return wanted.isEmpty() && (!strict || has.isEmpty());
        }
        Map<String, Object> required = DataNormalizers.active.normalize(itemId, wanted);
        return containsAllSubset(has, required) && (!strict || containsAllSubset(required, has));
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
