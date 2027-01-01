package com.ashfall.core.recipes.gen;

import com.ashfall.core.dynamic.BlueprintData;
import com.ashfall.core.recipes.Dsl;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/**
 * AI Matrix (docs/dynamic-recipes.md section 6). One step recipe per blueprint family (GT's lookup ignores NBT, so the family is the
 * item): the model card and the blueprint are kept (not consumed); 600 ticks at V[LuV], which the Matrix's modifier scales by the
 * blueprint's step number and the card's score.
 */
public final class GenAiMatrix {

    private GenAiMatrix() {}

    public static void register(RecipeOutput out) {
        for (String kind : BlueprintData.KINDS) {
            try {
                Dsl.gt(out, "ai_matrix", "ashfall:ai_matrix_step_" + kind)
                        .notConsumable("ashfall:ai_model_card")
                        .notConsumable("ashfall:blueprint_" + kind)
                        .CWUt(32)
                        .duration(600)
                        .EUt(32768)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:ai_matrix_step_" + kind, e);
            }
        }
        try {
            Dsl.gt(out, "assembler", "ashfall:quantum_computer")
                    .itemInputs("gtceu:zpm_machine_hull", "4x #gtceu:circuits/zpm", "2x gtceu:zpm_field_generator",
                            "4x gtceu:zpm_sensor", "16x gtceu:double_tungsten_steel_plate")
                    .itemOutputs("gtceu:quantum_computer")
                    .duration(800)
                    .EUt(122880)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:quantum_computer", e);
        }
        try {
            Dsl.gt(out, "assembler", "ashfall:ai_matrix")
                    .itemInputs("gtceu:luv_machine_hull", "4x #gtceu:circuits/luv", "2x gtceu:luv_field_generator",
                            "2x gtceu:luv_sensor", "8x gtceu:double_tungsten_steel_plate")
                    .itemOutputs("gtceu:ai_matrix")
                    .duration(600)
                    .EUt(30720)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:ai_matrix", e);
        }
    }
}
