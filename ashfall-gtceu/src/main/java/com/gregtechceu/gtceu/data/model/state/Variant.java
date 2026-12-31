package com.gregtechceu.gtceu.data.model.state;

import com.gregtechceu.gtceu.client.util.VariantRotations;

import net.minecraft.resources.Identifier;

import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

/**
 * One entry of a blockstate file: a model and how to rotate it.
 *
 * @param rotation the rotation, or null to leave it to what this variant is merged with
 */
public record Variant(@Nullable Identifier model, @Nullable Rotation rotation) {

    /**
     * A rotation in degrees. The model is first rolled around its front (z), then tilted (x) and finally turned (y),
     * see {@link VariantRotations}.
     */
    public record Rotation(int x, int y, int z) {}

    private static final Variant EMPTY = new Variant(null, null);

    public static Variant variant() {
        return EMPTY;
    }

    public static Variant model(Identifier model) {
        return new Variant(model, null);
    }

    public Variant withModel(Identifier model) {
        return new Variant(model, rotation);
    }

    public Variant withRotation(int x, int y, int z) {
        return new Variant(model, new Rotation(x, y, z));
    }

    /** Fills in what this variant does not define from the other one. */
    public Variant merge(Variant other) {
        return new Variant(model == null ? other.model : model, rotation == null ? other.rotation : rotation);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        if (model != null) json.addProperty("model", model.toString());
        if (rotation != null) {
            Rotation vanilla = VariantRotations.toVanilla(rotation.x, rotation.y, rotation.z);
            if (vanilla.x != 0) json.addProperty("x", vanilla.x);
            if (vanilla.y != 0) json.addProperty("y", vanilla.y);
            if (vanilla.z != 0) json.addProperty("z", vanilla.z);
        }
        return json;
    }
}
