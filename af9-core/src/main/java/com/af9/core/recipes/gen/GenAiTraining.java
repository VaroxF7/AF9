package com.af9.core.recipes.gen;

import com.af9.core.recipes.Dsl;

import net.minecraft.data.recipes.FinishedRecipe;

import java.util.function.Consumer;

/**
 * AI Trainer and model cards (docs/dynamic-recipes.md section 4). The training run is ONE fixed recipe (400 ticks, V[LuV], 32 CWU/t):
 * the AI Trainer's modifier scales its time and power by the version and effort set on its screen.
 */
public final class GenAiTraining {

    private GenAiTraining() {}

    public static void register(Consumer<FinishedRecipe> out) {
        try {
            Dsl.gt(out, "ai_training", "af9:ai_training_card")
                    .itemInputs("af9:ai_model_card_blank")
                    .itemOutputs("af9:ai_model_card")
                    .CWUt(32)
                    .duration(400)
                    .EUt(32768)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:ai_training_card", e);
        }
        try {
            Dsl.gt(out, "assembler", "af9:ai_model_card_blank")
                    .itemInputs("gtceu:data_orb", "2x #gtceu:circuits/luv", "4x gtceu:polybenzimidazole_foil")
                    .itemOutputs("af9:ai_model_card_blank")
                    .duration(400)
                    .EUt(30720)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:ai_model_card_blank", e);
        }
        try {
            Dsl.gt(out, "assembler", "af9:ai_trainer")
                    .itemInputs("gtceu:luv_machine_hull", "4x #gtceu:circuits/luv", "2x gtceu:luv_sensor",
                            "2x gtceu:luv_emitter", "8x gtceu:double_tungsten_steel_plate")
                    .itemOutputs("gtceu:ai_trainer")
                    .duration(600)
                    .EUt(30720)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:ai_trainer", e);
        }
    }
}
