package com.tterrag.registrate.providers.json;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Writes the {@code items/*.json} files, which tell the game what model an item uses. */
public final class ItemDefinitions {

    public static final Identifier MODEL = Identifier.withDefaultNamespace("model");
    public static final Identifier COLOR = Identifier.fromNamespaceAndPath("registrate", "item_color");
    public static final Identifier PROPERTY = Identifier.fromNamespaceAndPath("registrate", "item_property");

    /** The highest number of tinted layers of an item whose color is computed in code. */
    public static final int MAX_TINT_LAYERS = 10;

    private ItemDefinitions() {}

    /** An item which always uses the given model. */
    public static JsonObject simple(Identifier type, Identifier model, boolean tinted) {
        JsonObject root = new JsonObject();
        root.add("model", model(type, model, tinted));
        return root;
    }

    /** An item which picks a model by the overrides of the builder, or its own model if none apply. */
    public static JsonObject of(Identifier type, ItemModelBuilder builder, boolean tinted) {
        JsonObject root = new JsonObject();
        List<ItemModelBuilder.OverrideBuilder> overrides = builder.getOverrides();
        if (overrides.isEmpty()) {
            return simple(type, builder.getLocation(), tinted);
        }
        Set<String> keys = new TreeSet<>();
        overrides.forEach(o -> o.getPredicates().keySet().forEach(k -> keys.add(k.toString())));
        if (keys.size() != 1 || overrides.stream().anyMatch(o -> o.getPredicates().size() != 1)) {
            throw new IllegalStateException("Item " + builder.getLocation() + " must use exactly one predicate, but has " + keys);
        }
        JsonObject dispatch = new JsonObject();
        dispatch.addProperty("type", "minecraft:range_dispatch");
        dispatch.addProperty("property", PROPERTY.toString());
        dispatch.addProperty("key", keys.iterator().next());
        dispatch.add("fallback", model(type, builder.getLocation(), tinted));
        JsonArray entries = new JsonArray();
        for (ItemModelBuilder.OverrideBuilder override : overrides) {
            JsonObject entry = new JsonObject();
            entry.addProperty("threshold", override.getPredicates().values().iterator().next());
            entry.add("model", model(type, override.getModel().getLocation(), tinted));
            entries.add(entry);
        }
        dispatch.add("entries", entries);
        root.add("model", dispatch);
        return root;
    }

    private static JsonObject model(Identifier type, Identifier model, boolean tinted) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type.toString());
        json.addProperty("model", model.toString());
        if (tinted) {
            JsonArray tints = new JsonArray();
            for (int layer = 0; layer < MAX_TINT_LAYERS; layer++) {
                JsonObject tint = new JsonObject();
                tint.addProperty("type", COLOR.toString());
                tint.addProperty("layer", layer);
                tints.add(tint);
            }
            json.add("tints", tints);
        }
        return json;
    }
}
