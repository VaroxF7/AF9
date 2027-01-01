package com.ashfall.core.recipes.gen;

import com.ashfall.core.recipes.Dsl;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/** Naquadah Extractor: nether star shards and hydrogen to naquadah (docs/naquadah-extractor.md). */
public final class GenNaquadahExtractor {

    private GenNaquadahExtractor() {}

    public static void register(RecipeOutput out) {
        part0(out);
    }

    private static void part0(RecipeOutput out) {
        Dsl.json(out, "ashfall:naquadah_extractor", "{\"type\":\"minecraft:crafting_shaped\",\"pattern\":[\"CFC\",\"EHE\",\"MPM\"],\"key\":{\"C\":{\"tag\":\"gtceu:circuits/iv\"},\"F\":{\"item\":\"gtceu:iv_field_generator\"},\"E\":{\"item\":\"gtceu:iv_emitter\"},\"H\":{\"item\":\"gtceu:iv_machine_hull\"},\"M\":{\"item\":\"gtceu:iv_electric_motor\"},\"P\":{\"item\":\"gtceu:iv_electric_pump\"}},\"result\":{\"item\":\"gtceu:naquadah_extractor\"}}");
        try {
            Dsl.gt(out, "cutter", "ashfall:naquadah/nether_star_shards")
                    .itemInputs("minecraft:nether_star")
                    .inputFluids(Dsl.fluid("gtceu:lubricant", 50))
                    .itemOutputs("4x ashfall:nether_star_shard")
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:naquadah/nether_star_shards", e);
        }
        try {
            Dsl.gt(out, "naquadah_extraction", "ashfall:naquadah/extraction")
                    .itemInputs("2x ashfall:nether_star_shard")
                    .inputFluids(Dsl.fluid("gtceu:hydrogen", 4000))
                    .itemOutputs("2x gtceu:naquadah_dust")
                    .duration(600)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:naquadah/extraction", e);
        }
    }
}
