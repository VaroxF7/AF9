package com.gregtechceu.gtceu.data.model.state;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.TreeMap;

/** Writes a blockstate file with {@code variants}. */
public class MultiVariantGenerator implements BlockStateGenerator {

    private final Block block;
    private final Variant base;
    private @Nullable PropertyDispatch dispatch;

    private MultiVariantGenerator(Block block, Variant base) {
        this.block = block;
        this.base = base;
    }

    public static MultiVariantGenerator multiVariant(Block block) {
        return new MultiVariantGenerator(block, Variant.variant());
    }

    public static MultiVariantGenerator multiVariant(Block block, Variant base) {
        return new MultiVariantGenerator(block, base);
    }

    /** A block which looks the same in all states. */
    public static MultiVariantGenerator simple(Block block, Identifier model) {
        return new MultiVariantGenerator(block, Variant.model(model));
    }

    public MultiVariantGenerator with(PropertyDispatch dispatch) {
        dispatch.getProperties().forEach(property -> {
            if (block.getStateDefinition().getProperty(property.getName()) != property) {
                throw new IllegalStateException("Property " + property + " is not defined for block " + block);
            }
        });
        this.dispatch = dispatch;
        return this;
    }

    @Override
    public Block getBlock() {
        return block;
    }

    @Override
    public JsonElement get() {
        Map<String, Variant> variants = new TreeMap<>();
        if (dispatch == null) {
            variants.put("", base);
        } else {
            dispatch.getVariants().forEach((key, variant) -> variants.put(key, variant.merge(base)));
        }
        JsonObject variantsJson = new JsonObject();
        variants.forEach((key, variant) -> variantsJson.add(key, variant.toJson()));
        JsonObject json = new JsonObject();
        json.add("variants", variantsJson);
        return json;
    }
}
