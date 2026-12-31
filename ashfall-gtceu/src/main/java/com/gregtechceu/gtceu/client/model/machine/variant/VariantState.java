package com.gregtechceu.gtceu.client.model.machine.variant;

import com.gregtechceu.gtceu.client.model.GTBlockStateModel;
import com.gregtechceu.gtceu.client.model.machine.MachineModelLoader;

import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.model.ComposedModelState;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.datafixers.util.Either;
import com.mojang.math.OctahedralGroup;
import com.mojang.math.Quadrant;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;

/** One model of a machine or pipe part, and how it is turned. */
public record VariantState(Either<Identifier, UnbakedModel> model, OctahedralGroup rotation, boolean uvLocked,
                           int weight) {

    /** Combines the rotation of the block with the one of this variant. */
    public ModelState apply(ModelState blockState) {
        OctahedralGroup blockRotation = getRotation(blockState);
        if (blockRotation == null) {
            return new ComposedModelState(blockState, BlockModelRotation.get(this.rotation).transformation());
        }
        BlockModelRotation combined = BlockModelRotation.get(blockRotation.compose(this.rotation));
        return this.uvLocked ? combined.withUvLock() : combined;
    }

    private static @Nullable OctahedralGroup getRotation(ModelState state) {
        BlockModelRotation blockRotation = switch (state) {
            case BlockModelRotation rotation -> rotation;
            case BlockModelRotation.WithUvLock locked -> locked.parent();
            default -> null;
        };
        if (blockRotation == null) return null;
        for (OctahedralGroup group : OctahedralGroup.values()) {
            if (BlockModelRotation.get(group) == blockRotation) return group;
        }
        return null;
    }

    public static class Deserializer implements JsonDeserializer<VariantState> {

        @Override
        public VariantState deserialize(JsonElement json, Type type, JsonDeserializationContext context)
                                                                                                         throws JsonParseException {
            JsonObject obj = json.getAsJsonObject();
            var model = MachineModelLoader.parseVariant(obj.get("model"), context);
            OctahedralGroup rotation = GTBlockStateModel.Unbaked.rotation(
                    getQuadrant(obj, "x"), getQuadrant(obj, "y"), getQuadrant(obj, "z"));
            boolean isUvLock = GsonHelper.getAsBoolean(obj, "uvlock", false);
            int weight = GsonHelper.getAsInt(obj, "weight", 1);
            if (weight < 1) {
                throw new JsonParseException("Invalid weight " + weight + " found, expected integer >= 1");
            }
            return new VariantState(model, rotation, isUvLock, weight);
        }

        @SuppressWarnings("deprecation")
        private static Quadrant getQuadrant(JsonObject json, String axis) {
            return Quadrant.parseJson(GsonHelper.getAsInt(json, axis, 0));
        }
    }
}
