package com.af9.core.recipes.gen;

import com.af9.core.recipes.Dsl;

import net.minecraft.data.recipes.FinishedRecipe;

import java.util.function.Consumer;

/** Naquadah Extractor: nether star shards and hydrogen to naquadah (docs/naquadah-extractor.md). */
public final class GenNaquadahExtractor {

    private GenNaquadahExtractor() {}

    public static void register(Consumer<FinishedRecipe> out) {
        part0(out);
    }

    private static void part0(Consumer<FinishedRecipe> out) {
        Dsl.json(out, "af9:naquadah_extractor", "{\"type\":\"minecraft:crafting_shaped\",\"pattern\":[\"CFC\",\"EHE\",\"MPM\"],\"key\":{\"C\":{\"tag\":\"gtceu:circuits/iv\"},\"F\":{\"item\":\"gtceu:iv_field_generator\"},\"E\":{\"item\":\"gtceu:iv_emitter\"},\"H\":{\"item\":\"gtceu:iv_machine_hull\"},\"M\":{\"item\":\"gtceu:iv_electric_motor\"},\"P\":{\"item\":\"gtceu:iv_electric_pump\"}},\"result\":{\"item\":\"gtceu:naquadah_extractor\"}}");
        try {
            Dsl.gt(out, "cutter", "af9:naquadah/nether_star_shards")
                    .itemInputs("minecraft:nether_star")
                    .inputFluids(Dsl.fluid("gtceu:lubricant", 50))
                    .itemOutputs("4x af9:nether_star_shard")
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:naquadah/nether_star_shards", e);
        }
        try {
            Dsl.gt(out, "naquadah_extraction", "af9:naquadah/extraction")
                    .circuit(1)
                    .itemInputs("2x af9:nether_star_shard")
                    .inputFluids(Dsl.fluid("gtceu:hydrogen", 4000))
                    .itemOutputs("2x gtceu:naquadah_dust")
                    .duration(600)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:naquadah/extraction", e);
        }
    }
}
