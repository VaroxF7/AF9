package com.af9.core.startup.machines;

import com.af9.core.machine.QuantumComputerMachine;
import com.af9.core.startup.AF9Machines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

/**
 * AF9 - Quantum Computer (docs/dynamic-recipes.md section 8): the placeholder 5x5x5 (a shell of Large-Scale Assembler Casing round a
 * fusion glass core). Its tier is the energy hatches' tier, ZPM at least ({@link QuantumComputerMachine}); it runs no recipe of its own.
 * Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class QuantumComputer {

    private QuantumComputer() {}

    public static void register() {
        AF9Machines.multiblock("quantum_computer", QuantumComputerMachine::new, b -> b
                .langValue("Quantum Computer")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(GTRecipeTypes.DUMMY_RECIPES)
                .appearanceBlock(AF9Machines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AF9Machines.lines("af9.quantum_computer.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCCCC", "CCCCC", "CCCCC", "CCCCC", "CCCCC")
                    .aisle("CCCCC", "C   C", "C   C", "C   C", "CCCCC")
                    .aisle("CCCCC", "C   C", "C G C", "C   C", "CCCCC")
                    .aisle("CCCCC", "C   C", "C   C", "C   C", "CCCCC")
                    .aisle("CCCCC", "CCKCC", "CCCCC", "CCCCC", "CCCCC")
                    .where('K', Predicates.controller(Predicates.blocks(definition.get())))
                    .where('G', AF9Machines.blocks("gtceu:fusion_glass"))
                    .where(' ', Predicates.any())
                    .where('C', AF9Machines.blocks("gtceu:large_scale_assembler_casing")
                        .or(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .or(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AF9Machines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AF9Machines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
