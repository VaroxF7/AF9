package com.ashfall.quests.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Clean-room representation of an icon rendered on a chapter, quest, or task node.
 */
public sealed interface QuestIcon permits QuestIcon.ItemIcon, QuestIcon.TextureIcon {

    String type();

    record ItemIcon(String itemId, Map<String, Object> components, Map<String, Object> forgeCaps)
            implements QuestIcon {
        public ItemIcon {
            Objects.requireNonNull(itemId, "itemId");
            components = components == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(components));
            forgeCaps = forgeCaps == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(forgeCaps));
        }

        public ItemIcon(String itemId) {
            this(itemId, Map.of(), Map.of());
        }

        @Override
        public String type() {
            return "item";
        }
    }

    record TextureIcon(String textureId) implements QuestIcon {
        public TextureIcon {
            Objects.requireNonNull(textureId, "textureId");
        }

        @Override
        public String type() {
            return "texture";
        }
    }
}
