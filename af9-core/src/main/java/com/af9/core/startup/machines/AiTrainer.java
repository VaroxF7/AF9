package com.af9.core.startup.machines;

import com.af9.core.machine.AiTrainerMachine;
import com.af9.core.startup.AF9Machines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;

/**
 * AF9 - AI Trainer (docs/dynamic-recipes.md section 4): the placeholder 3x3x3 (the Large Chemical Reactor's size), a hall of
 * Large-Scale Assembler Casing round a PTFE pipe casing core. It trains a model card; version and effort are set on its screen
 * ({@link AiTrainerMachine}). Hatches have a maximum only. Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class AiTrainer {

    private AiTrainer() {}

    public static void register() {
        AF9Machines.multiblock("ai_trainer", AiTrainerMachine::new, b -> b
                .langValue("AI Trainer")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AF9Machines.type("ai_training"))
                .recipeModifiers(AiTrainerMachine.TRAIN)
                .appearanceBlock(AF9Machines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AF9Machines.lines("af9.ai_trainer.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCC", "CCC", "CCC")
                    .aisle("CCC", "CFC", "CCC")
                    .aisle("CCC", "CKC", "CCC")
                    .where('K', Predicates.controller(Predicates.blocks(definition.get())))
                    .where('F', AF9Machines.blocks("gtceu:ptfe_pipe_casing"))
                    .where('C', AF9Machines.blocks("gtceu:large_scale_assembler_casing")
                        .or(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .or(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .or(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .or(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 1))
                        .or(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AF9Machines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AF9Machines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
