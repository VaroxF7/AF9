package com.ashfall.core.recipes;

import net.minecraft.data.recipes.RecipeOutput;

import java.util.function.Consumer;

/**
 * The data center's recipes (docs/datacenter.md): the Cooling Fluid, the Evaporation Tower's recipe, and the crafting of the
 * racks, modules, Evaporation Tower and the tower's blocks. The crafting is a first pass (ingredients
 * of GregTech's mid game, steel to stainless steel); balancing comes with the quest line.
 */
final class DatacenterRecipes {

    private DatacenterRecipes() {}

    static void register(RecipeOutput out) {
        try {
            // cooling fluid: water thinned with ethanol (an antifreeze that does not boil away); 3 buckets of it
            Dsl.gt(out, "mixer", "ashfall:cooling_fluid")
                    .circuit(1)
                    .inputFluids(Dsl.fluid("gtceu:distilled_water", 2000), Dsl.fluid("gtceu:ethanol", 1000))
                    .outputFluids(Dsl.fluid("gtceu:cooling_fluid", 3000))
                    .duration(100)
                    .EUt(30)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:cooling_fluid", e);
        }
        try {
            // the tower: the hot fluid gives its heat to the air and 10 mB in, 10 mB out, 1 s at LV; a little of it leaves as steam, replaced with water
            Dsl.gt(out, "evaporation_cooling", "ashfall:evaporation_cooling")
                    .inputFluids(Dsl.fluid("gtceu:hot_cooling_fluid", 10), Dsl.fluid("minecraft:water", 1))
                    .outputFluids(Dsl.fluid("gtceu:cooling_fluid", 10))
                    .duration(20)
                    .EUt(32)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("ashfall:evaporation_cooling", e);
        }

        shaped(out, "server_rack", "gtceu:server_rack", 1, "[\"PPP\",\"CHC\",\"PFP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"C\":{\"item\":\"gtceu:copper_single_cable\"},"
                        + "\"H\":{\"item\":\"gtceu:mv_machine_hull\"},\"F\":{\"item\":\"gtceu:steel_frame\"}}");
        shaped(out, "computing_module", "ashfall:computing_module", 1, "[\"PUP\",\"RCR\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"U\":{\"item\":\"gtceu:cpu_chip\"},"
                        + "\"R\":{\"item\":\"gtceu:ram_chip\"},\"C\":{\"tag\":\"gtceu:circuits/mv\"},"
                        + "\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        shaped(out, "badge_module", "ashfall:badge_module", 1, "[\"PPP\",\"CDC\",\"PPP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"D\":{\"item\":\"gtceu:data_stick\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/lv\"}}");
        shaped(out, "hosting_module", "ashfall:hosting_module", 1, "[\"PRP\",\"RCR\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"R\":{\"item\":\"gtceu:ram_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        shaped(out, "storage_bay_module", "ashfall:storage_bay_module", 1, "[\"PRP\",\"CCC\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"R\":{\"item\":\"gtceu:ram_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},"
                        + "\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        shaped(out, "network_module", "ashfall:network_module", 1, "[\"PPP\",\"BCB\",\"PFP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"B\":{\"item\":\"gtceu:copper_single_cable\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},\"F\":{\"item\":\"ae2:fluix_smart_cable\"}}");
        shaped(out, "co_processing_module", "ashfall:co_processing_module", 1, "[\"PUP\",\"UCU\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"U\":{\"item\":\"gtceu:cpu_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        // the higher tiers upgrade the one below with the chips of their age
        shaped(out, "co_processing_module_iv", "ashfall:co_processing_module_iv", 1, "[\"PUP\",\"CMC\",\"PHP\"]",
                "{\"P\":{\"item\":\"gtceu:tungsten_steel_plate\"},\"U\":{\"item\":\"gtceu:qbit_cpu_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/iv\"},\"M\":{\"item\":\"ashfall:co_processing_module\"},"
                        + "\"H\":{\"item\":\"gtceu:iv_machine_hull\"}}");
        shaped(out, "co_processing_module_uv", "ashfall:co_processing_module_uv", 1, "[\"PUP\",\"CMC\",\"PHP\"]",
                "{\"P\":{\"item\":\"gtceu:naquadah_alloy_plate\"},\"U\":{\"item\":\"gtceu:nano_cpu_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/uv\"},\"M\":{\"item\":\"ashfall:co_processing_module_iv\"},"
                        + "\"H\":{\"item\":\"gtceu:uv_machine_hull\"}}");
        shaped(out, "evaporation_tower", "gtceu:evaporation_tower", 1, "[\"PRP\",\"MHM\",\"PCP\"]",
                "{\"P\":{\"item\":\"gtceu:stainless_steel_plate\"},\"R\":{\"item\":\"gtceu:steel_rotor\"},"
                        + "\"M\":{\"item\":\"gtceu:mv_electric_motor\"},\"H\":{\"item\":\"gtceu:mv_machine_hull\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"}}");
    }

    private static void shaped(RecipeOutput out, String name, String result, int count, String pattern,
                               String key) {
        Dsl.json(out, "ashfall:" + name, "{\"type\":\"minecraft:crafting_shaped\",\"pattern\":" + pattern + ",\"key\":" + key
                + ",\"result\":{\"item\":\"" + result + "\",\"count\":" + count + "}}");
    }
}
