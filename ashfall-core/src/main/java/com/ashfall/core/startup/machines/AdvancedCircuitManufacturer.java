package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.ChipFoundryMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Advanced Circuit Manufacturer: the circuit plant of the Genesis pack (its
 * startup_scripts/Startup/Multiblock Registry/advanced_circuit_manufacturer.js), structure and blocks as they were there.
 * It makes the Pico circuits (server_scripts/mods/gtceu/circuits_ashfall.js); the controller's recipe is in
 * server_scripts/mods/gtceu/advanced_circuit_manufacturer.js.
 *
 * 17 wide, 5 high, 5 deep: a hall of Large-Scale Assembler Casing in the middle (laminated glass front and back, the
 * controller under the front window), a line of molybdenum disilicide coils with a PTFE pipe casing at its centre and
 * tungsten carbide frames at both ends running through it, tungstensteel gearboxes beside the hall and two wings of
 * nonconducting casing. Rows bottom -&gt; top, aisles back -&gt; front (the controller's last).
 */
public final class AdvancedCircuitManufacturer {

    private AdvancedCircuitManufacturer() {}

    public static void register() {
        AshfallMachines.multiblock("advanced_circuit_manufacturer", ChipFoundryMachine::new, b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("advanced_circuit_manufacturer"))
                // a parallel hatch multiplies the runs; perfect overclocks
                .recipeModifiers(ChipFoundryMachine.DESIGN, GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AshfallMachines.lines("ashfall.advanced_circuit_manufacturer.tooltip.", 4))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("#######C#C#######", "######CCCCC######", "#####CCGGGCC#####", "######CCCCC######", "#######C#C#######")
                    .aisle("######CCCCC######", "###DDDCCCCCDDD###", "#DD###Y###Y###DD#", "###DDDCCCCCDDD###", "######CCCCC######")
                    .aisle("#####CCCCCCC#####", "##DDDD#PBP#DDDD##", "ZZZZPPPPFPPPPZZZZ", "##DDDD#PBP#DDDD##", "#####CCCCCCC#####")
                    .aisle("######CCCCC######", "###DDDCCCCCDDD###", "#DD###Y###Y###DD#", "###DDDCCCCCDDD###", "######CCCCC######")
                    .aisle("#######C#C#######", "######CCKCC######", "#####CCGGGCC#####", "######CCCCC######", "#######C#C#######")
                    .where('K', Predicates.controller(definition))
                    .where('G', AshfallMachines.blocks("gtceu:laminated_glass"))
                    .where('Y', AshfallMachines.blocks("gtceu:tungstensteel_gearbox"))
                    .where('P', AshfallMachines.blocks("gtceu:molybdenum_disilicide_coil_block"))
                    .where('D', AshfallMachines.blocks("gtceu:nonconducting_casing"))
                    .where('F', AshfallMachines.blocks("gtceu:ptfe_pipe_casing"))
                    .where('Z', AshfallMachines.blocks("gtceu:tungsten_carbide_frame"))
                    .where('B', AshfallMachines.blocks("gtceu:assembly_line_grating"))
                    // any casing of the hall may be a part; parts have a maximum only, never a required count
                    // (setMaxGlobalLimited(max, preview count)). The Pico recipes draw 300 A of UHV: a laser target hatch
                    // carries that.
                    .where('C', AshfallMachines.blocks("gtceu:large_scale_assembler_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.INPUT_LASER).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(4, 2))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(4, 2))
                        .and(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('#', Predicates.any())
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
