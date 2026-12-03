package com.af9.core.recipes.gen;

import com.af9.core.recipes.Dsl;

import net.minecraft.data.recipes.FinishedRecipe;

import java.util.function.Consumer;

/**
 * The first AI-designed circuit, UHV (docs/dynamic-recipes.md section 10): the minimum bill of the Advanced Circuit Manufacturer. The recipe has
 * the data key {@code af9_chip}; {@code ChipFoundryMachine} scales every input by the model's badness (10x for the least approved model),
 * stretches the run, and writes the design on the circuit.
 */
public final class GenAiChips {

    private GenAiChips() {}

    public static void register(Consumer<FinishedRecipe> out) {
        try {
            Dsl.gt(out, "advanced_circuit_manufacturer", "af9:ai_circuit_uhv")
                    .itemInputs("128x af9:qram_chip", "16x af9:qlos_chip", "8x af9:interconnect_pallet",
                            "4x gtceu:sanguinite_wire_spool", "2x gtceu:osmiridium_wire_spool")
                    .inputFluids(Dsl.fluid("gtceu:high_grade_solder", 1152), Dsl.fluid("gtceu:living_solder", 576),
                            Dsl.fluid("gtceu:polybenzimidazole", 1152), Dsl.fluid("gtceu:plasma_solder", 720))
                    .itemOutputs("af9:ai_circuit_uhv")
                    .addData("af9_chip", "uhv")
                    .CWUt(64)
                    .duration(600)
                    .EUt(2097152)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:ai_circuit_uhv", e);
        }
    }
}
