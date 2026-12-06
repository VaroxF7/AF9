package com.af9.core.recipes;

import net.minecraft.data.recipes.FinishedRecipe;

import java.util.function.Consumer;

/**
 * The data center's recipes (docs/datacenter.md): the Cooling Fluid, the Evaporation Tower's recipe, and the crafting of the
 * racks, modules, Evaporation Tower and the tower's blocks. The crafting is a first pass (ingredients
 * of GregTech's mid game, steel to stainless steel); balancing comes with the quest line.
 */
final class DatacenterRecipes {

    private DatacenterRecipes() {}

    static void register(Consumer<FinishedRecipe> out) {
        try {
            // cooling fluid: water thinned with ethanol (an antifreeze that does not boil away); 3 buckets of it
            Dsl.gt(out, "mixer", "af9:cooling_fluid")
                    .circuit(1)
                    .inputFluids(Dsl.fluid("gtceu:distilled_water", 2000), Dsl.fluid("gtceu:ethanol", 1000))
                    .outputFluids(Dsl.fluid("gtceu:cooling_fluid", 3000))
                    .duration(100)
                    .EUt(30)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:cooling_fluid", e);
        }
        try {
            // the tower: the hot fluid gives its heat to the air and 10 mB in, 10 mB out, 1 s at LV; a little of it leaves as steam, replaced with water
            Dsl.gt(out, "evaporation_cooling", "af9:evaporation_cooling")
                    .inputFluids(Dsl.fluid("gtceu:hot_cooling_fluid", 10), Dsl.fluid("minecraft:water", 1))
                    .outputFluids(Dsl.fluid("gtceu:cooling_fluid", 10))
                    .duration(20)
                    .EUt(32)
                    .save();
        } catch (RuntimeException e) {
            Dsl.fail("af9:evaporation_cooling", e);
        }

        shaped(out, "server_rack", "gtceu:server_rack", 1, "[\"PPP\",\"CHC\",\"PFP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"C\":{\"item\":\"gtceu:copper_single_cable\"},"
                        + "\"H\":{\"item\":\"gtceu:mv_machine_hull\"},\"F\":{\"item\":\"gtceu:steel_frame\"}}");
        shaped(out, "computing_module", "af9:computing_module", 1, "[\"PUP\",\"RCR\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"U\":{\"item\":\"gtceu:cpu_chip\"},"
                        + "\"R\":{\"item\":\"gtceu:ram_chip\"},\"C\":{\"tag\":\"gtceu:circuits/mv\"},"
                        + "\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        shaped(out, "badge_module", "af9:badge_module", 1, "[\"PPP\",\"CDC\",\"PPP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"D\":{\"item\":\"gtceu:data_stick\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/lv\"}}");
        shaped(out, "hosting_module", "af9:hosting_module", 1, "[\"PRP\",\"RCR\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"R\":{\"item\":\"gtceu:ram_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        shaped(out, "storage_bay_module", "af9:storage_bay_module", 1, "[\"PRP\",\"CCC\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"R\":{\"item\":\"gtceu:ram_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},"
                        + "\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        shaped(out, "network_module", "af9:network_module", 1, "[\"PPP\",\"BCB\",\"PFP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"B\":{\"item\":\"gtceu:copper_single_cable\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},\"F\":{\"item\":\"ae2:fluix_smart_cable\"}}");
        shaped(out, "co_processing_module", "af9:co_processing_module", 1, "[\"PUP\",\"UCU\",\"PBP\"]",
                "{\"P\":{\"item\":\"gtceu:steel_plate\"},\"U\":{\"item\":\"gtceu:cpu_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"},\"B\":{\"item\":\"gtceu:copper_single_cable\"}}");
        // the higher tiers upgrade the one below with the chips of their age
        shaped(out, "co_processing_module_iv", "af9:co_processing_module_iv", 1, "[\"PUP\",\"CMC\",\"PHP\"]",
                "{\"P\":{\"item\":\"gtceu:tungsten_steel_plate\"},\"U\":{\"item\":\"gtceu:qbit_cpu_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/iv\"},\"M\":{\"item\":\"af9:co_processing_module\"},"
                        + "\"H\":{\"item\":\"gtceu:iv_machine_hull\"}}");
        shaped(out, "co_processing_module_uv", "af9:co_processing_module_uv", 1, "[\"PUP\",\"CMC\",\"PHP\"]",
                "{\"P\":{\"item\":\"gtceu:naquadah_alloy_plate\"},\"U\":{\"item\":\"gtceu:nano_cpu_chip\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/uv\"},\"M\":{\"item\":\"af9:co_processing_module_iv\"},"
                        + "\"H\":{\"item\":\"gtceu:uv_machine_hull\"}}");
        shaped(out, "evaporation_tower", "gtceu:evaporation_tower", 1, "[\"PRP\",\"MHM\",\"PCP\"]",
                "{\"P\":{\"item\":\"gtceu:stainless_steel_plate\"},\"R\":{\"item\":\"gtceu:steel_rotor\"},"
                        + "\"M\":{\"item\":\"gtceu:mv_electric_motor\"},\"H\":{\"item\":\"gtceu:mv_machine_hull\"},"
                        + "\"C\":{\"tag\":\"gtceu:circuits/mv\"}}");
    }

    private static void shaped(Consumer<FinishedRecipe> out, String name, String result, int count, String pattern,
                               String key) {
        Dsl.json(out, "af9:" + name, "{\"type\":\"minecraft:crafting_shaped\",\"pattern\":" + pattern + ",\"key\":" + key
                + ",\"result\":{\"item\":\"" + result + "\",\"count\":" + count + "}}");
    }
}
