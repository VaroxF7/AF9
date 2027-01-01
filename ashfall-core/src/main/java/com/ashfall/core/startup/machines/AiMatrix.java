package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.AiMatrixMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;

/**
 * Ashfall - AI Matrix (docs/dynamic-recipes.md section 6): the placeholder 3x3x3 of the AI Trainer's family with a laminated glass core
 * (the hero a later model lights up). It holds a model card and a blueprint and improves the blueprint step by step
 * ({@link AiMatrixMachine}). Hatches have a maximum only. Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class AiMatrix {

    private AiMatrix() {}

    public static void register() {
        AshfallMachines.multiblock("ai_matrix", AiMatrixMachine::new, b -> b
                .lang("AI Matrix")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("ai_matrix"))
                .recipeModifiers(AiMatrixMachine.STEP)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AshfallMachines.lines("ashfall.ai_matrix.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCC", "CCC", "CCC")
                    .aisle("CCC", "CGC", "CCC")
                    .aisle("CCC", "CKC", "CCC")
                    .where('K', Predicates.controller(definition))
                    .where('G', AshfallMachines.blocks("gtceu:laminated_glass"))
                    .where('C', AshfallMachines.blocks("gtceu:large_scale_assembler_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
