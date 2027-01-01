package com.ashfall.core.recipes.gen;

import com.ashfall.core.recipes.Dsl;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/** Rare Earth Works: monazite and bastnasite to ten rare earth metals (docs/rare-earth-works.md). Materials: AshfallMaterials.rareEarthWorks. */
public final class GenRareEarthWorks {

    private GenRareEarthWorks() {}

    public static void register(RecipeOutput out) {
        part0(out);
    }

    private static void part0(RecipeOutput out) {
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/butyraldehyde_hydroformylation")
                    .circuit(1)
                    .notConsumable("gtceu:cobalt_dust")
                    .inputFluids(Dsl.fluid("gtceu:propene", 1000), Dsl.fluid("gtceu:carbon_monoxide", 1000), Dsl.fluid("gtceu:hydrogen", 1000))
                    .outputFluids(Dsl.fluid("gtceu:butyraldehyde", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/butyraldehyde_hydroformylation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/ethylhexenal_aldol")
                    .circuit(2)
                    .notConsumable("gtceu:sodium_hydroxide_dust")
                    .inputFluids(Dsl.fluid("gtceu:butyraldehyde", 2000))
                    .outputFluids(Dsl.fluid("gtceu:ethylhexenal", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/ethylhexenal_aldol", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/two_ethylhexanol_hydrogenation")
                    .circuit(3)
                    .notConsumable("gtceu:nickel_dust")
                    .inputFluids(Dsl.fluid("gtceu:ethylhexenal", 1000), Dsl.fluid("gtceu:hydrogen", 2000))
                    .outputFluids(Dsl.fluid("gtceu:two_ethylhexanol", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/two_ethylhexanol_hydrogenation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/d2ehpa_esterification")
                    .itemInputs("gtceu:phosphorus_pentoxide_dust")
                    .inputFluids(Dsl.fluid("gtceu:two_ethylhexanol", 4000))
                    .outputFluids(Dsl.fluid("gtceu:d2ehpa", 2000), Dsl.fluid("minecraft:water", 1000))
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/d2ehpa_esterification", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/bastnasite_roast")
                    .itemInputs("4x gtceu:purified_bastnasite_ore")
                    .inputFluids(Dsl.fluid("gtceu:oxygen", 1000))
                    .itemOutputs("3x gtceu:mixed_rare_earth_oxides_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrofluoric_acid", 1000))
                    .blastFurnaceTemp(1800)
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/bastnasite_roast", e);
        }
        try {
            Dsl.gt(out, "large_chemical_reactor", "ashfall:rare_earth/monazite_caustic_cracking")
                    .itemInputs("2x gtceu:purified_monazite_ore", "3x gtceu:sodium_hydroxide_dust")
                    .inputFluids(Dsl.fluid("minecraft:water", 1000))
                    .itemOutputs("2x gtceu:rare_earth_hydroxide_cake_dust", "gtceu:sodium_phosphate_dust")
                    .chancedOutput("gtceu:thorium_dust", 2500, 0)
                    .duration(300)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/monazite_caustic_cracking", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/mixed_re_chloride_from_oxides")
                    .itemInputs("4x gtceu:mixed_rare_earth_oxides_dust")
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 6000))
                    .outputFluids(Dsl.fluid("gtceu:mixed_re_chloride_liquor", 4000), Dsl.fluid("minecraft:water", 3000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/mixed_re_chloride_from_oxides", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/mixed_re_chloride_from_hydroxides")
                    .itemInputs("4x gtceu:rare_earth_hydroxide_cake_dust")
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 6000))
                    .outputFluids(Dsl.fluid("gtceu:mixed_re_chloride_liquor", 4000), Dsl.fluid("minecraft:water", 6000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/mixed_re_chloride_from_hydroxides", e);
        }
        try {
            Dsl.gt(out, "large_chemical_reactor", "ashfall:rare_earth/sx_light_heavy")
                    .notConsumableFluid(Dsl.fluid("gtceu:d2ehpa", 100))
                    .inputFluids(Dsl.fluid("gtceu:mixed_re_chloride_liquor", 4000), Dsl.fluid("gtceu:hydrochloric_acid", 1000))
                    .outputFluids(Dsl.fluid("gtceu:light_re_chloride", 2500), Dsl.fluid("gtceu:heavy_re_chloride", 1500))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/sx_light_heavy", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/sodium_formate")
                    .itemInputs("gtceu:sodium_hydroxide_dust")
                    .inputFluids(Dsl.fluid("gtceu:carbon_monoxide", 1000))
                    .itemOutputs("gtceu:sodium_formate_dust")
                    .duration(200)
                    .EUt(120)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/sodium_formate", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/sodium_oxalate")
                    .itemInputs("2x gtceu:sodium_formate_dust")
                    .itemOutputs("gtceu:sodium_oxalate_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrogen", 1000))
                    .blastFurnaceTemp(1800)
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/sodium_oxalate", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/light_re_oxalate")
                    .itemInputs("3x gtceu:sodium_oxalate_dust")
                    .inputFluids(Dsl.fluid("gtceu:light_re_chloride", 2500))
                    .itemOutputs("2x gtceu:light_re_oxalate_dust", "6x gtceu:salt_dust")
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/light_re_oxalate", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:rare_earth/heavy_re_oxalate")
                    .itemInputs("2x gtceu:sodium_oxalate_dust")
                    .inputFluids(Dsl.fluid("gtceu:heavy_re_chloride", 1500))
                    .itemOutputs("2x gtceu:heavy_re_oxalate_dust", "4x gtceu:salt_dust")
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/heavy_re_oxalate", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/light_re_calcination")
                    .itemInputs("2x gtceu:light_re_oxalate_dust")
                    .itemOutputs("2x gtceu:light_re_oxide_mix_dust")
                    .outputFluids(Dsl.fluid("gtceu:carbon_dioxide", 3000))
                    .blastFurnaceTemp(1800)
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/light_re_calcination", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/heavy_re_calcination")
                    .itemInputs("2x gtceu:heavy_re_oxalate_dust")
                    .itemOutputs("2x gtceu:heavy_re_oxide_mix_dust")
                    .outputFluids(Dsl.fluid("gtceu:carbon_dioxide", 3000))
                    .blastFurnaceTemp(1800)
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/heavy_re_calcination", e);
        }
        try {
            Dsl.gt(out, "large_chemical_reactor", "ashfall:rare_earth/light_cascade_1")
                    .circuit(1)
                    .itemInputs("4x gtceu:light_re_oxide_mix_dust")
                    .notConsumableFluid(Dsl.fluid("gtceu:d2ehpa", 100))
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .itemOutputs("gtceu:lanthanum_oxide_dust", "2x gtceu:cerium_oxide_dust", "gtceu:praseodymium_oxide_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/light_cascade_1", e);
        }
        try {
            Dsl.gt(out, "large_chemical_reactor", "ashfall:rare_earth/light_cascade_2")
                    .circuit(2)
                    .itemInputs("4x gtceu:light_re_oxide_mix_dust")
                    .notConsumableFluid(Dsl.fluid("gtceu:d2ehpa", 100))
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .itemOutputs("2x gtceu:neodymium_oxide_dust", "gtceu:samarium_oxide_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/light_cascade_2", e);
        }
        try {
            Dsl.gt(out, "large_chemical_reactor", "ashfall:rare_earth/heavy_cascade_1")
                    .circuit(1)
                    .itemInputs("4x gtceu:heavy_re_oxide_mix_dust")
                    .notConsumableFluid(Dsl.fluid("gtceu:d2ehpa", 100))
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .itemOutputs("gtceu:europium_oxide_dust", "gtceu:gadolinium_oxide_dust", "gtceu:terbium_oxide_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/heavy_cascade_1", e);
        }
        try {
            Dsl.gt(out, "large_chemical_reactor", "ashfall:rare_earth/heavy_cascade_2")
                    .circuit(2)
                    .itemInputs("4x gtceu:heavy_re_oxide_mix_dust")
                    .notConsumableFluid(Dsl.fluid("gtceu:d2ehpa", 100))
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .itemOutputs("2x gtceu:yttrium_oxide_dust", "gtceu:lutetium_oxide_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/heavy_cascade_2", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/lanthanum_calciothermic")
                    .itemInputs("5x gtceu:lanthanum_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:lanthanum_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(1800)
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/lanthanum_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/cerium_calciothermic")
                    .itemInputs("5x gtceu:cerium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:cerium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(1800)
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/cerium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/praseodymium_calciothermic")
                    .itemInputs("5x gtceu:praseodymium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:praseodymium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(1800)
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/praseodymium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/neodymium_calciothermic")
                    .itemInputs("5x gtceu:neodymium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:neodymium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(1800)
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/neodymium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/samarium_calciothermic")
                    .itemInputs("5x gtceu:samarium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:samarium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(2700)
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/samarium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/europium_calciothermic")
                    .itemInputs("5x gtceu:europium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:europium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(2700)
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/europium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/gadolinium_calciothermic")
                    .itemInputs("5x gtceu:gadolinium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:gadolinium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(3600)
                    .duration(400)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/gadolinium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/terbium_calciothermic")
                    .itemInputs("5x gtceu:terbium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:terbium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(3600)
                    .duration(400)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/terbium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/yttrium_calciothermic")
                    .itemInputs("5x gtceu:yttrium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:yttrium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(3600)
                    .duration(400)
                    .EUt(7680)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/yttrium_calciothermic", e);
        }
        try {
            Dsl.gt(out, "electric_blast_furnace", "ashfall:rare_earth/lutetium_calciothermic")
                    .itemInputs("5x gtceu:lutetium_oxide_dust", "3x gtceu:calcium_dust")
                    .inputFluids(Dsl.fluid("gtceu:argon", 1000))
                    .itemOutputs("2x gtceu:lutetium_dust", "3x gtceu:quicklime_dust")
                    .blastFurnaceTemp(4500)
                    .duration(400)
                    .EUt(30720)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:rare_earth/lutetium_calciothermic", e);
        }
    }
}
