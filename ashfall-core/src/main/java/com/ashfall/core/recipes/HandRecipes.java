package com.ashfall.core.recipes;

import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.function.Consumer;

/**
 * Recipes that were KubeJS scripts with logic the recorder cannot turn into a flat list: they ask GregTech or Java
 * for something while they run (the material registry, a ChemicalHelper lookup).
 */
public final class HandRecipes {

    private HandRecipes() {}

    static void register(RecipeOutput out) {
        fusionReactor(out);
        wireSpools(out);
        spaceMining(out);
        spacePumping(out);
        sulfurCaves(out);
    }

    /** fusion_reactor.js: the Fusion Reactor Mk1 and anti matter plasma. */
    private static void fusionReactor(RecipeOutput out) {
        Removals.filter().output("gtceu:luv_fusion_reactor").remove();
        try {
            // the scan: GT's single ITBTC wire (whatever its id), else the superconducting coil
            ItemStack wire = ChemicalHelper.get(TagPrefix.wireGtSingle,
                    GTMaterials.IndiumTinBariumTitaniumCuprate);
            String scan = wire.isEmpty() ? "gtceu:superconducting_coil"
                    : BuiltInRegistries.ITEM.getKey(wire.getItem()).toString();
            Dsl.gt(out, "assembly_line", "ashfall:fusion_reactor_mk1")
                    .itemInputs("gtceu:superconducting_coil", "4x #gtceu:circuits/zpm",
                            "3x gtceu:double_plutonium_241_plate", "4x gtceu:plutonium_239_ingot",
                            "2x gtceu:double_osmiridium_plate", "2x gtceu:iv_field_generator",
                            "64x gtceu:uhpic_chip", "32x gtceu:indium_tin_barium_titanium_cuprate_single_wire",
                            "8x ashfall:vpu_chip", "8x ashfall:spin_logic_chip", "8x ashfall:photonic_ic_chip",
                            "4x gtceu:fusion_glass")
                    .inputFluids(Dsl.fluid("gtceu:soldering_alloy", 2304))
                    .inputFluids(Dsl.fluid("gtceu:niobium_titanium", 2304))
                    .itemOutputs("gtceu:luv_fusion_reactor")
                    .scannerResearch(scan, null, 8192, 1, 1200)
                    .duration(1000)
                    .EUt(32768)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:fusion_reactor_mk1", e);
        }
        try {
            Dsl.gt(out, "mega_fusion_reactor", "ashfall:anti_matter_plasma")
                    .inputFluids(Dsl.fluid("gtceu:niobium_plasma", 4000), Dsl.fluid("gtceu:sulfur_plasma", 4000),
                            Dsl.fluid("gtceu:nickel_plasma", 4000))
                    .outputFluids(Dsl.fluid("gtceu:anti_matter_plasma", 2000))
                    .duration(160)
                    .EUt(4194304)
                    .fusionStartEU(640000000L)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:anti_matter_plasma", e);
        }
    }

    /** wire_spools.js: 64 fine wires wind to one spool, for every material with fine wire. */
    private static void wireSpools(RecipeOutput out) {
        for (Material material : GTRegistries.MATERIALS) {
            if (!material.hasFlag(MaterialFlags.GENERATE_FINE_WIRE)) continue;
            if (material.hasFlag(MaterialFlags.DISABLE_MATERIAL_RECIPES)) continue;
            String name = material.getName();
            try {
                Dsl.gt(out, "spooling", "ashfall:spool_" + name)
                        .circuit(2) // GT winds its coils from the same wire with a rod and circuit 1
                        .itemInputs("64x #forge:fine_wires/" + name)
                        .itemOutputs("gtceu:" + name + "_wire_spool")
                        .duration((int) Math.max(20, material.getMass() * 4))
                        .EUt(32)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail("ashfall:spool_" + name, e);
            }
        }
    }

    /**
     * The asteroids of each drone tier, as many as there are veins of it (OreCatalog.veinIds, which cannot be asked yet when
     * the recipes are made; the server check compares).
     */
    public static final int[] ASTEROIDS = { 25, 12, 2, 10 };

    /** The Space Elevator's ore expeditions: one recipe for each asteroid, picked by the programmed circuit. */
    private static void spaceMining(RecipeOutput out) {
        String[] drill = { "tungsten_carbide", "hsse", "naquadah_alloy", "neutronium" };
        String[] crate = { "stainless_steel", "titanium", "tungsten_steel", "tungsten_steel" };
        int[] hydrogen = { 64000, 80000, 96000, 100000 };
        String[] coolant = { "hydrogen", "argon", "xenon", "endion" };
        int[] coolantMb = { 50000, 64000, 80000, 100000 };
        for (int tier = 1; tier <= 4; tier++) {
            for (int circuit = 1; circuit <= ASTEROIDS[tier - 1]; circuit++) {
                String id = "ashfall:space_mining_mk" + tier + "_" + circuit;
                try {
                    Dsl.gt(out, "space_mining", id)
                            .notConsumable("ashfall:space_mining_drone_mk" + tier)
                            .circuit(circuit)
                            .itemInputs("gtceu:" + drill[tier - 1] + "_drill_head", "gtceu:" + crate[tier - 1] + "_crate")
                            .inputFluids(Dsl.fluid("gtceu:hydrogen", hydrogen[tier - 1]))
                            .inputFluids(Dsl.fluid("gtceu:supercooled_" + coolant[tier - 1], coolantMb[tier - 1]))
                            .addData("ashfall_expedition", 1)
                            .addData("ashfall_module", Math.min(tier, 3))
                            .duration(24000 + 16000 * (tier - 1))
                            .EUt(524288, 4)
                            .save();
                } catch (RuntimeException e) {
                    Dsl.fail(id, e);
                }
            }
        }
    }

    /**
     * space_elevator.js: the Pumping Module's recipes, one a fluid of PlanetCatalog. The flight costs of the drone that reaches
     * the planet (hydrogen, coolant), a UV recipe of 4 amps whatever the drone, and a time that rises along the table from
     * 1200 s to 3600 s. The recipe names its fluid in the data too (ashfall_cargo): the module's run reads it from there.
     */
    private static void spacePumping(RecipeOutput out) {
        // [hydrogen mB, coolant, coolant mB] by drone tier - 1 (the same numbers as the expeditions in GenSpaceElevator)
        int[] hydrogen = { 64000, 80000, 96000, 100000 };
        String[] coolant = { "gtceu:supercooled_hydrogen", "gtceu:supercooled_argon", "gtceu:supercooled_xenon", "gtceu:supercooled_endion" };
        int[] coolantMb = { 50000, 64000, 80000, 100000 };
        var cargoes = com.ashfall.core.elevator.PlanetCatalog.all();
        int[] perDrone = new int[5];
        for (int i = 0; i < cargoes.size(); i++) {
            var cargo = cargoes.get(i);
            String id = "ashfall:space_pumping_" + cargo.planet() + "_" + cargo.gas();
            try {
                int tier = cargo.drone();
                perDrone[tier]++;
                int seconds = 1200 + (int) (Math.round(2400.0 * i / Math.max(1, cargoes.size() - 1) / 60) * 60);
                var fluidId = BuiltInRegistries.FLUID.getKey(cargo.fluid());
                Dsl.gt(out, "space_pumping", id)
                        .notConsumable("ashfall:space_mining_drone_mk" + tier)
                        .circuit(perDrone[tier])
                        .inputFluids(Dsl.fluid("gtceu:hydrogen", hydrogen[tier - 1]))
                        .inputFluids(Dsl.fluid(coolant[tier - 1], coolantMb[tier - 1]))
                        .outputFluids(Dsl.fluid(String.valueOf(fluidId), cargo.millibuckets()))
                        .addData("ashfall_cargo", cargo.code())
                        .duration(seconds * 20)
                        .EUt(524288, 4)
                        .save();
            } catch (RuntimeException e) {
                Dsl.fail(id, e);
            }
        }
    }

    /**
     * The sulfur and cinnabar blocks back to dust: a full block, its stairs and its walls give one dust, a slab half of
     * it, a spike (four make a block) a quarter, potent sulfur nine.
     */
    private static void sulfurCaves(RecipeOutput out) {
        for (String rock : new String[] { "sulfur", "cinnabar" }) {
            String dust = "gtceu:" + rock + "_dust", small = "gtceu:small_" + rock + "_dust";
            for (String name : new String[] { rock, "polished_" + rock, rock + "_brick" }) {
                macerate(out, name.endsWith("_brick") ? name + "s" : name, dust, 98);
                macerate(out, name + "_stairs", dust, 98);
                macerate(out, name + "_wall", dust, 98);
                macerate(out, name + "_slab", "2x " + small, 49);
            }
            macerate(out, "chiseled_" + rock, dust, 98);
        }
        macerate(out, "sulfur_spike", "gtceu:small_sulfur_dust", 25);
        macerate(out, "potent_sulfur", "9x gtceu:sulfur_dust", 882); // crafted from nine blocks
    }

    private static void macerate(RecipeOutput out, String block, String dust, int ticks) {
        String id = "ashfall:macerate_" + block;
        try {
            Dsl.gt(out, "macerator", id)
                    .itemInputs("minecraft:" + block)
                    .itemOutputs(dust)
                    .duration(ticks)
                    .EUt(2)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail(id, e);
        }
    }
}
