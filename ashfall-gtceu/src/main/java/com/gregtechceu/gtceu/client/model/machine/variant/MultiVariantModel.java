package com.gregtechceu.gtceu.client.model.machine.variant;

import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.model.WeightedBakedModel;

import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.util.random.WeightedList;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/** One or more variants, one of which is picked at random. */
public record MultiVariantModel(List<VariantState> variants) implements ResolvableModel {

    @Override
    public void resolveDependencies(Resolver resolver) {
        for (VariantState variant : this.variants) {
            GTModelBaking.resolveDependencies(variant.model(), resolver);
        }
    }

    public BakedModel bake(ModelBaker baker, ModelState state) {
        if (this.variants.size() == 1) {
            return bake(baker, state, this.variants.getFirst());
        }
        WeightedList.Builder<BakedModel> models = WeightedList.builder();
        for (VariantState variant : this.variants) {
            models.add(bake(baker, state, variant), variant.weight());
        }
        return new WeightedBakedModel(models.build());
    }

    private static BakedModel bake(ModelBaker baker, ModelState state, VariantState variant) {
        return GTModelBaking.bake(baker, variant.model(), variant.apply(state));
    }

    public static class Deserializer implements JsonDeserializer<MultiVariantModel> {

        public MultiVariantModel deserialize(JsonElement json, Type type,
                                             JsonDeserializationContext context) throws JsonParseException {
            List<VariantState> variants = new ArrayList<>();
            if (json.isJsonArray()) {
                JsonArray array = json.getAsJsonArray();
                if (array.isEmpty()) {
                    throw new JsonParseException("Empty variant array");
                }

                for (JsonElement v : array) {
                    variants.add(context.deserialize(v, VariantState.class));
                }
            } else {
                variants.add(context.deserialize(json, VariantState.class));
            }

            return new MultiVariantModel(variants);
        }
    }
}
