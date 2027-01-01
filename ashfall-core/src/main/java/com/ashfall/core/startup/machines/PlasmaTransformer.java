package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.PlasmaTransformerMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Plasma Transformer: condenses superstate plasmas to solid plates at XPS (Star Matter Plasma Steel for the NVM boards;
 * the DTPF forges the superstate). Recipes: recipes/gen. 3 x 4 x 3 condenser, aisles back -> front, rows bottom -> top.
 * Controller front-bottom-centre.
 */
public final class PlasmaTransformer {

    private PlasmaTransformer() {}

    public static void register() {
        AshfallMachines.multiblock("plasma_transformer", PlasmaTransformerMachine::new, b -> b
                .lang("Plasma Transformer")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("plasma_transform"))
                .recipeModifiers(GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(GTBlocks.CASING_STAINLESS_CLEAN)
                .tooltips(AshfallMachines.lines("ashfall.plasma_transformer.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                        .aisle("XXX", "XXX", "XXX", "XXX")
                        .aisle("XXX", "X#X", "X#X", "XXX")
                        .aisle("XSX", "X#X", "X#X", "XXX")
                        .where('S', Predicates.controller(definition))
                        // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count))
                        .where('X', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get())
                                .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                                .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(1, 1))
                                .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1, 1))
                                .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                                .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                        .where('#', Predicates.air())
                        .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_clean_stainless_steel"),
                        AshfallMachines.rl("gtceu:block/multiblock/assembly_line")));
    }
}
