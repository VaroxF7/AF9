package com.ashfall.core.recipes;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/**
 * Ashfall's GregTech recipes, written in Java and registered through GregTech's addon hook
 * ({@link com.ashfall.core.AshfallAddon#addRecipes}). They replace the KubeJS server scripts one theme at a time; the id of
 * every recipe is the one the script gave it ({@code ashfall:<name>}).
 */
public final class AshfallRecipes {

    private AshfallRecipes() {}

    public static void register(RecipeOutput out) {
        Removals.reset();
        Patches.register();
        GtOverrides.register();
        HandRecipes.register(out);
        AcceleratorRecipes.register(out);
        Ethylene.register(out);
        DatacenterRecipes.register(out);
        com.ashfall.core.recipes.gen.GenAll.register(out);
        Dsl.logSkipped();
    }

    /** Late-game ethylene (was server_scripts/mods/gtceu/ethylene.js; spec docs/green-chemistry.md section 7). */
    private static final class Ethylene {

        static void register(RecipeOutput out) {
            try {
                Dsl.gt(out, "large_chemical_reactor", "ashfall:syngas_gasification")
                        .itemInputs("4x gtceu:carbon_dust")
                        .inputFluids(Dsl.fluid("minecraft:water", 4000))
                        .outputFluids(Dsl.fluid("gtceu:carbon_monoxide", 4000), Dsl.fluid("gtceu:hydrogen", 4000))
                        .duration(200)
                        .EUt(32768)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:syngas_gasification", e);
            }
            try {
                Dsl.gt(out, "large_chemical_reactor", "ashfall:syngas_gasification_coke")
                        .itemInputs("4x gtceu:coke_dust")
                        .inputFluids(Dsl.fluid("minecraft:water", 4000))
                        .outputFluids(Dsl.fluid("gtceu:carbon_monoxide", 4000), Dsl.fluid("gtceu:hydrogen", 4000))
                        .duration(200)
                        .EUt(32768)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:syngas_gasification_coke", e);
            }
            try {
                Dsl.gt(out, "large_chemical_reactor", "ashfall:methanol_from_syngas")
                        .circuit(3)
                        .inputFluids(Dsl.fluid("gtceu:carbon_monoxide", 4000), Dsl.fluid("gtceu:hydrogen", 8000))
                        .outputFluids(Dsl.fluid("gtceu:methanol", 4000))
                        .duration(200)
                        .EUt(32768)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:methanol_from_syngas", e);
            }
            try {
                Dsl.gt(out, "large_chemical_reactor", "ashfall:mto_ethylene")
                        .circuit(1)
                        .notConsumable("gtceu:zeolite_dust")
                        .inputFluids(Dsl.fluid("gtceu:methanol", 8000))
                        .outputFluids(Dsl.fluid("gtceu:ethylene", 4000), Dsl.fluid("minecraft:water", 8000))
                        .duration(200)
                        .EUt(32768)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:mto_ethylene", e);
            }
            try {
                Dsl.gt(out, "large_chemical_reactor", "ashfall:mto_olefins_mixed")
                        .circuit(2)
                        .notConsumable("gtceu:zeolite_dust")
                        .inputFluids(Dsl.fluid("gtceu:methanol", 12000))
                        .outputFluids(Dsl.fluid("gtceu:ethylene", 3000), Dsl.fluid("gtceu:propene", 2000), Dsl.fluid("minecraft:water", 12000))
                        .duration(200)
                        .EUt(32768)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:mto_olefins_mixed", e);
            }
        }
    }
}
