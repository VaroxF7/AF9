package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.AiTrainerMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;

/**
 * Ashfall - AI Trainer (docs/dynamic-recipes.md section 4): the placeholder 3x3x3 (the Large Chemical Reactor's size), a hall of
 * Large-Scale Assembler Casing round a PTFE pipe casing core. It trains a model card; version and effort are set on its screen
 * ({@link AiTrainerMachine}). Hatches have a maximum only. Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class AiTrainer {

    private AiTrainer() {}

    public static void register() {
        AshfallMachines.multiblock("ai_trainer", AiTrainerMachine::new, b -> b
                .lang("AI Trainer")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("ai_training"))
                .recipeModifiers(AiTrainerMachine.TRAIN)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:large_scale_assembler_casing"))
                .tooltips(AshfallMachines.lines("ashfall.ai_trainer.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCC", "CCC", "CCC")
                    .aisle("CCC", "CFC", "CCC")
                    .aisle("CCC", "CKC", "CCC")
                    .where('K', Predicates.controller(definition))
                    .where('F', AshfallMachines.blocks("gtceu:ptfe_pipe_casing"))
                    .where('C', AshfallMachines.blocks("gtceu:large_scale_assembler_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/gcym/large_scale_assembling_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor")));
    }
}
