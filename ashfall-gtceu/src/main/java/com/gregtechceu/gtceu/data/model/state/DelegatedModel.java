package com.gregtechceu.gtceu.data.model.state;

import net.minecraft.resources.Identifier;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.function.Supplier;

/** A model file which takes everything from its parent. */
public record DelegatedModel(Identifier parent) implements Supplier<JsonElement> {

    @Override
    public JsonElement get() {
        JsonObject json = new JsonObject();
        json.addProperty("parent", parent.toString());
        return json;
    }
}
