package com.ashfall.core.recipes.gen;

import com.ashfall.core.recipes.Dsl;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/** Refrigerants: R-22 and R-134a (docs/refrigerants.md). Materials: AshfallMaterials.refrigerants. */
public final class GenRefrigerants {

    private GenRefrigerants() {}

    public static void register(RecipeOutput out) {
        part0(out);
    }

    private static void part0(RecipeOutput out) {
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:refrigerants/antimony_pentachloride")
                    .circuit(1)
                    .itemInputs("2x gtceu:antimony_dust")
                    .inputFluids(Dsl.fluid("gtceu:chlorine", 5000))
                    .outputFluids(Dsl.fluid("gtceu:antimony_pentachloride", 2000))
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:refrigerants/antimony_pentachloride", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:refrigerants/chlorodifluoromethane")
                    .notConsumableFluid(Dsl.fluid("gtceu:antimony_pentachloride", 100))
                    .inputFluids(Dsl.fluid("gtceu:chloroform", 1000), Dsl.fluid("gtceu:hydrofluoric_acid", 2000))
                    .outputFluids(Dsl.fluid("gtceu:chlorodifluoromethane", 1000), Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .duration(300)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:refrigerants/chlorodifluoromethane", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:refrigerants/tetrachloroethane")
                    .circuit(2)
                    .inputFluids(Dsl.fluid("gtceu:dichloroethane", 1000), Dsl.fluid("gtceu:chlorine", 2000))
                    .outputFluids(Dsl.fluid("gtceu:tetrachloroethane", 1000), Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .duration(300)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:refrigerants/tetrachloroethane", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:refrigerants/trichloroethylene")
                    .circuit(3)
                    .inputFluids(Dsl.fluid("gtceu:tetrachloroethane", 1000))
                    .outputFluids(Dsl.fluid("gtceu:trichloroethylene", 1000), Dsl.fluid("gtceu:hydrochloric_acid", 1000))
                    .duration(300)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:refrigerants/trichloroethylene", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:refrigerants/chlorotrifluoroethane")
                    .notConsumable("gtceu:chromium_dust")
                    .inputFluids(Dsl.fluid("gtceu:trichloroethylene", 1000), Dsl.fluid("gtceu:hydrofluoric_acid", 3000))
                    .outputFluids(Dsl.fluid("gtceu:chlorotrifluoroethane", 1000), Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .duration(400)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:refrigerants/chlorotrifluoroethane", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:refrigerants/tetrafluoroethane")
                    .notConsumable("gtceu:chromium_dust")
                    .inputFluids(Dsl.fluid("gtceu:chlorotrifluoroethane", 1000), Dsl.fluid("gtceu:hydrofluoric_acid", 1000))
                    .outputFluids(Dsl.fluid("gtceu:tetrafluoroethane", 1000), Dsl.fluid("gtceu:hydrochloric_acid", 1000))
                    .duration(400)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:refrigerants/tetrafluoroethane", e);
        }
    }
}
