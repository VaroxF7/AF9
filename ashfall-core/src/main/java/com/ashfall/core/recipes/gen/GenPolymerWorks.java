package com.ashfall.core.recipes.gen;

import com.ashfall.core.recipes.Dsl;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/** Polymer Works: Nylon 6,6 and Kevlar, the way industry makes them (docs/polymer-works.md). Materials: AshfallMaterials.polymerWorks. */
public final class GenPolymerWorks {

    private GenPolymerWorks() {}

    public static void register(RecipeOutput out) {
        part0(out);
    }

    private static void part0(RecipeOutput out) {
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:para_xylene_methylation")
                    .circuit(1)
                    .inputFluids(Dsl.fluid("gtceu:toluene", 1000), Dsl.fluid("gtceu:methanol", 1000))
                    .outputFluids(Dsl.fluid("gtceu:para_xylene", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:para_xylene_methylation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:terephthalic_acid_oxidation")
                    .notConsumable("gtceu:cobalt_dust")
                    .inputFluids(Dsl.fluid("gtceu:para_xylene", 1000), Dsl.fluid("gtceu:oxygen", 3000))
                    .itemOutputs("gtceu:terephthalic_acid_dust")
                    .outputFluids(Dsl.fluid("minecraft:water", 2000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:terephthalic_acid_oxidation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:terephthaloyl_chloride")
                    .itemInputs("gtceu:terephthalic_acid_dust")
                    .inputFluids(Dsl.fluid("gtceu:thionyl_chloride", 2000))
                    .itemOutputs("gtceu:terephthaloyl_chloride_dust")
                    .outputFluids(Dsl.fluid("gtceu:sulfur_dioxide", 2000), Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:terephthaloyl_chloride", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:chloronitrobenzene_nitration")
                    .circuit(1)
                    .inputFluids(Dsl.fluid("gtceu:chlorobenzene", 1000), Dsl.fluid("gtceu:nitric_acid", 1000))
                    .outputFluids(Dsl.fluid("gtceu:chloronitrobenzene", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(200)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:chloronitrobenzene_nitration", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:para_nitroaniline_amination")
                    .circuit(2)
                    .inputFluids(Dsl.fluid("gtceu:chloronitrobenzene", 1000), Dsl.fluid("gtceu:ammonia", 1000))
                    .itemOutputs("gtceu:para_nitroaniline_dust")
                    .outputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:para_nitroaniline_amination", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:para_phenylenediamine_hydrogenation")
                    .itemInputs("gtceu:para_nitroaniline_dust")
                    .notConsumable("gtceu:nickel_dust")
                    .inputFluids(Dsl.fluid("gtceu:hydrogen", 3000))
                    .itemOutputs("gtceu:para_phenylenediamine_dust")
                    .outputFluids(Dsl.fluid("minecraft:water", 2000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:para_phenylenediamine_hydrogenation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:para_phenylenediamine_zinc_amalgam")
                    .itemInputs("gtceu:para_nitroaniline_dust", "gtceu:zincarry_dust")
                    .inputFluids(Dsl.fluid("gtceu:hydrochloric_acid", 6000))
                    .itemOutputs("gtceu:para_phenylenediamine_dust", "4x gtceu:zinc_chloride_dust")
                    .outputFluids(Dsl.fluid("gtceu:mercury", 1000), Dsl.fluid("minecraft:water", 2000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:para_phenylenediamine_zinc_amalgam", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:gamma_butyrolactone_hydrogenation")
                    .itemInputs("gtceu:maleic_anhydride_dust")
                    .notConsumable("gtceu:copper_dust")
                    .inputFluids(Dsl.fluid("gtceu:hydrogen", 3000))
                    .outputFluids(Dsl.fluid("gtceu:gamma_butyrolactone", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:gamma_butyrolactone_hydrogenation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:methylamine_synthesis")
                    .circuit(3)
                    .inputFluids(Dsl.fluid("gtceu:ammonia", 1000), Dsl.fluid("gtceu:methanol", 1000))
                    .outputFluids(Dsl.fluid("gtceu:methylamine", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(200)
                    .EUt(120)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:methylamine_synthesis", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:nmp_synthesis")
                    .circuit(4)
                    .inputFluids(Dsl.fluid("gtceu:gamma_butyrolactone", 1000), Dsl.fluid("gtceu:methylamine", 1000))
                    .outputFluids(Dsl.fluid("gtceu:n_methyl_2_pyrrolidone", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:nmp_synthesis", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:cyclohexanone_oxidation")
                    .circuit(5)
                    .notConsumable("gtceu:cobalt_dust")
                    .inputFluids(Dsl.fluid("gtceu:cyclohexane", 1000), Dsl.fluid("gtceu:oxygen", 1000))
                    .outputFluids(Dsl.fluid("gtceu:cyclohexanone", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:cyclohexanone_oxidation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:adipic_acid_nitric_oxidation")
                    .circuit(6)
                    .inputFluids(Dsl.fluid("gtceu:cyclohexanone", 1000), Dsl.fluid("gtceu:nitric_acid", 2000))
                    .itemOutputs("gtceu:adipic_acid_dust")
                    .outputFluids(Dsl.fluid("gtceu:nitrous_oxide", 1000), Dsl.fluid("minecraft:water", 1000))
                    .duration(300)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:adipic_acid_nitric_oxidation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:adiponitrile_ammoxidation")
                    .itemInputs("gtceu:adipic_acid_dust")
                    .notConsumableFluid(Dsl.fluid("gtceu:phosphoric_acid", 100))
                    .inputFluids(Dsl.fluid("gtceu:ammonia", 2000))
                    .outputFluids(Dsl.fluid("gtceu:adiponitrile", 1000), Dsl.fluid("minecraft:water", 4000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:adiponitrile_ammoxidation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:hexamethylenediamine_hydrogenation")
                    .notConsumable("gtceu:nickel_dust")
                    .inputFluids(Dsl.fluid("gtceu:adiponitrile", 1000), Dsl.fluid("gtceu:hydrogen", 4000))
                    .itemOutputs("gtceu:hexamethylenediamine_dust")
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:hexamethylenediamine_hydrogenation", e);
        }
        try {
            Dsl.gt(out, "mixer", "ashfall:nylon_salt")
                    .itemInputs("gtceu:hexamethylenediamine_dust", "gtceu:adipic_acid_dust")
                    .itemOutputs("2x gtceu:nylon_salt_dust")
                    .duration(100)
                    .EUt(120)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:nylon_salt", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:nylon_6_6_polymerisation")
                    .itemInputs("gtceu:nylon_salt_dust")
                    .inputFluids(Dsl.fluid("gtceu:nitrogen", 1000))
                    .outputFluids(Dsl.fluid("gtceu:nylon_6_6", 288), Dsl.fluid("minecraft:water", 2000))
                    .duration(400)
                    .EUt(480)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:nylon_6_6_polymerisation", e);
        }
        try {
            Dsl.gt(out, "chemical_reactor", "ashfall:kevlar_polycondensation")
                    .itemInputs("gtceu:para_phenylenediamine_dust", "gtceu:terephthaloyl_chloride_dust")
                    .inputFluids(Dsl.fluid("gtceu:n_methyl_2_pyrrolidone", 200))
                    .outputFluids(Dsl.fluid("gtceu:kevlar", 288), Dsl.fluid("gtceu:hydrochloric_acid", 2000))
                    .duration(400)
                    .EUt(1920)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:kevlar_polycondensation", e);
        }
    }
}
