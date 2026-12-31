package com.gregtechceu.gtceu.client.model.pipe;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.model.machine.MachineModelLoader;
import com.gregtechceu.gtceu.client.model.machine.variant.MultiVariantModel;

import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.model.StandardModelParameters;
import net.neoforged.neoforge.client.model.UnbakedModelLoader;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.util.*;

public class PipeModelLoader implements UnbakedModelLoader<UnbakedPipeModel> {

    public static final PipeModelLoader INSTANCE = new PipeModelLoader();
    public static final Identifier ID = GTCEu.id("pipe");
    public static final String PRIMARY_CENTER_KEY = "center";
    public static final Set<String> CENTER_KEYS = Set.of(PRIMARY_CENTER_KEY, "core", "null", "none");

    @Override
    public UnbakedPipeModel read(JsonObject json, JsonDeserializationContext context) throws JsonParseException {
        // load the inner models
        final Map<Direction, MultiVariantModel> parts = new HashMap<>();
        if (json.has("parts")) {
            JsonObject variantsJson = GsonHelper.getAsJsonObject(json, "parts");
            for (Map.Entry<String, JsonElement> entry : variantsJson.entrySet()) {
                Direction direction = Direction.byName(entry.getKey());
                if (direction == null && !CENTER_KEYS.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                    throw new JsonParseException("Invalid pipe model part specifier " + entry.getKey());
                }
                if (direction == null && parts.get(null) != null) {
                    throw new JsonParseException("Cannot specify more than one 'center' model for a pipe model");
                }

                parts.put(direction, MachineModelLoader.GSON.fromJson(entry.getValue(), MultiVariantModel.class));
            }
        }
        // and the restrictors
        final Map<Direction, MultiVariantModel> restrictors = new HashMap<>();
        if (json.has("restrictors")) {
            JsonObject variantsJson = GsonHelper.getAsJsonObject(json, "restrictors");
            for (Map.Entry<String, JsonElement> entry : variantsJson.entrySet()) {
                Direction direction = Direction.byName(entry.getKey());
                if (direction == null) {
                    throw new JsonParseException("Invalid pipe model part specifier " + entry.getKey());
                }
                restrictors.put(direction, MachineModelLoader.GSON.fromJson(entry.getValue(), MultiVariantModel.class));
            }
        }

        return new UnbakedPipeModel(StandardModelParameters.parse(json, context), parts, restrictors);
    }
}
