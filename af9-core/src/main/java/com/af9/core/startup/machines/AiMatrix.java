package com.af9.core.startup.machines;

import com.af9.core.machine.AiMatrixMachine;
import com.af9.core.startup.AF9Machines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;

/**
 * AF9 - AI Matrix (docs/dynamic-recipes.md section 6): the placeholder 3x3x3 of the AI Trainer's family with a laminated glass core
 * (the hero a later model lights up). It holds a model card and a blueprint and improves the blueprint step by step
 * ({@link AiMatrixMachine}). Hatches have a maximum only. Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class AiMatrix {

    private AiMatrix() {}

    public static void register() {
        AF9Machines.multiblock("ai_matrix", AiMatrixMachine::new, b -> b
                .langValue("AI Matrix")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AF9Machines.type("ai_matrix"))
                .recipeModifiers(AiMatrixMachine.STEP)
                .appearanceBlock(AF9Machines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AF9Machines.lines("af9.ai_matrix.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCC", "CCC", "CCC")
                    .aisle("CCC", "CGC", "CCC")
                    .aisle("CCC", "CKC", "CCC")
                    .where('K', Predicates.controller(Predicates.blocks(definition.get())))
                    .where('G', AF9Machines.blocks("gtceu:laminated_glass"))
                    .where('C', AF9Machines.blocks("gtceu:large_scale_assembler_casing")
                        .or(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .or(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 1))
                        .or(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AF9Machines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AF9Machines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
