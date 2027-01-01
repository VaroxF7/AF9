package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.StagedAssemblyMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Staged Assembly: a multiblock that builds its recipes in stages. Spec: this file's tooltips.
 * One recipe carries every stage's inputs; the machine (Ashfall Core: StagedAssemblyMachine, StagedRecipeLogic)
 * runs the stages one after the other and only accepts exactly the running stage's inputs, so each stage is
 * fed separately. Recipes: server_scripts/mods/gtceu/staged_assembly.js
 */
public final class StagedAssembly {

    private StagedAssembly() {}

    public static void register() {
        // Assembly hall: solid steel shell with glass bands, the controller front-bottom-centre.
        // 3 x 3 x 4, aisles back -> front (controller), rows bottom -> top.

        AshfallMachines.multiblock("staged_assembly", holder -> new StagedAssemblyMachine(holder), b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("staged_assembly"))
                .recipeModifiers(GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .tooltips(AshfallMachines.lines("ashfall.staged_assembly.tooltip.", 4))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCC", "CCC", "CCC")
                    .aisle("CCC", "C#C", "CCC")
                    .aisle("CGC", "G#G", "CGC")
                    .aisle("CSC", "CCC", "CCC")
                    .where('S', Predicates.controller(definition))
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count))
                    .where('C', Predicates.blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 2))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 2))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('G', AshfallMachines.blocks("gtceu:tempered_glass"))
                    .where('#', Predicates.air())
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_solid_steel"),
                    AshfallMachines.rl("gtceu:block/multiblock/assembly_line")));
    }
}
