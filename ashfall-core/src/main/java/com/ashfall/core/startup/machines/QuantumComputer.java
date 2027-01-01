package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.QuantumComputerMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

/**
 * Ashfall - Quantum Computer (docs/dynamic-recipes.md section 8): the placeholder 5x5x5 (a shell of Large-Scale Assembler Casing round a
 * fusion glass core). Its tier is the energy hatches' tier, ZPM at least ({@link QuantumComputerMachine}); it runs no recipe of its own.
 * Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class QuantumComputer {

    private QuantumComputer() {}

    public static void register() {
        AshfallMachines.multiblock("quantum_computer", QuantumComputerMachine::new, b -> b
                .lang("Quantum Computer")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(GTRecipeTypes.DUMMY_RECIPES)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AshfallMachines.lines("ashfall.quantum_computer.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCCCC", "CCCCC", "CCCCC", "CCCCC", "CCCCC")
                    .aisle("CCCCC", "C   C", "C   C", "C   C", "CCCCC")
                    .aisle("CCCCC", "C   C", "C G C", "C   C", "CCCCC")
                    .aisle("CCCCC", "C   C", "C   C", "C   C", "CCCCC")
                    .aisle("CCCCC", "CCKCC", "CCCCC", "CCCCC", "CCCCC")
                    .where('K', Predicates.controller(definition))
                    .where('G', AshfallMachines.blocks("gtceu:fusion_glass"))
                    .where(' ', Predicates.any())
                    .where('C', AshfallMachines.blocks("gtceu:large_scale_assembler_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
