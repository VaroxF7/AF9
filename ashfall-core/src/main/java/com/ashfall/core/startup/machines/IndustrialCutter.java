package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.AshfallMachineModels;
import com.ashfall.core.machine.IndustrialCutterMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Industrial Cutting Machine: GTNH's Industrial Cutting Machine (GT5-Unofficial, MTEIndustrialCuttingMachine,
 * LGPL-3.0; credits in CREDITS-textures.md, licence in licenses/) copied into GTCEu: the same 9 x 4 x 3 structure with
 * its purple Cutting Factory Frame casings, frame boxes (tungsten carbide here for GTNH's tantalum carbide), a glass
 * window in the front and the back, and in the middle the animated saw blade with the original sprites and spin-up
 * (ashfall-core SawBladeRender). It replaces GTCEu's Large Cutting Saw (gtceu:large_cutter, removed in the fork) and runs
 * both of that machine's modes: the Cutting Machine's recipes (gtceu:cutter) and the Lathe's (gtceu:lathe), switched
 * with GT's mode tab. Controller logic: ashfall-core IndustrialCutterMachine.
 *
 * Rows bottom -&gt; top, aisles back -&gt; front (the controller's last); GTNH's slices, reversed. The controller sits in the
 * front, third column of the shape, one row above the floor; the blade is centred 2.5 columns along from it, 1 block
 * behind it, at the floor's top (ashfall-core renders it: back 1, side 2.5, up 0, 3 x 3 blocks). The hatches go in the
 * casings 'D' (maximums only, never a required count: setMaxGlobalLimited(max, preview count)). GTNH's black steel
 * sheet metal is a steel frame here. A space in GTNH's shape is anything ('#').
 */
public final class IndustrialCutter {

    private IndustrialCutter() {}

    public static void register() {
        AshfallMachines.multiblock("industrial_cutting_machine", holder -> new IndustrialCutterMachine(holder), b -> b
                .lang("Industrial Cutting Machine")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("cutter"), AshfallMachines.type("lathe"))
                // a parallel hatch multiplies the cuts; perfect overclocks
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:cutter_casing"))
                .tooltips(AshfallMachines.lines("ashfall.industrial_cutting_machine.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("#DDDDDDDB", "#DDAAAADB", "#DDAAAADB", "##DBBBBB#")
                    .aisle("CDCCCCCC#", "CDB####C#", "CD#####C#", "BCCDDDDD#")
                    .aisle("#DDDDDDDB", "#DKAAAADB", "#DDAAAADB", "##DBBBBB#")
                    .where('K', Predicates.controller(definition))
                    .where('A', AshfallMachines.blocks("gtceu:laminated_glass"))
                    .where('B', AshfallMachines.blocks("gtceu:tungsten_carbide_frame"))
                    .where('C', AshfallMachines.blocks("gtceu:steel_frame"))
                    .where('D', AshfallMachines.blocks("ashfall:cutter_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.MUFFLER).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('#', Predicates.any())
                    .build())
                // Cutting Factory Frame casings with GTNH's controller face, and the saw blade (ashfall-core SawBladeRender)
                .model(AshfallMachineModels.workableCasingWithSawBlade(AshfallMachines.rl("ashfall:block/cutter_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/industrial_cutter"), 1, 2.5f, 0, 3))
                .hasBER(true));
    }
}
