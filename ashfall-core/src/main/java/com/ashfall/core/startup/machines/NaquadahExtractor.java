package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.NaquadahExtractorMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Naquadah Extractor: the only machine that makes naquadah from something other than rock. A Nether Star Shard
 * and hydrogen in a column of nichrome coils: the field round the tritanium column strips the star's matter down to
 * naquadah, a small amount per shard (2 shards + 4,000 mB hydrogen: 2 naquadah dust). A 3 x 3 x 5 tower of stable
 * titanium casings. Hatches go in the casings (maximums only). Console: ashfall-core NaquadahExtractorMachine (the generic process
 * console plus readouts of the shards and hydrogen). Recipes: recipes/gen/GenNaquadahExtractor.java.
 * Spec: docs/naquadah-extractor.md
 */
public final class NaquadahExtractor {

    private NaquadahExtractor() {}

    public static void register() {
        AshfallMachines.multiblock("naquadah_extractor", holder -> new NaquadahExtractorMachine(holder), b -> b
                .lang("Naquadah Extractor")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("naquadah_extraction"))
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_NON_PERFECT)
                .appearanceBlock(GTBlocks.CASING_TITANIUM_STABLE)
                .tooltips(AshfallMachines.lines("ashfall.naquadah_extractor.tooltip.", 3))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("XXX", "XXX", "XXX", "XXX", "XXX")
                    .aisle("XXX", "XCX", "XPX", "XCX", "XXX")
                    .aisle("XXX", "XXX", "XSX", "XXX", "XXX")
                    .where('S', Predicates.controller(definition))
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count))
                    .where('X', Predicates.blocks(GTBlocks.CASING_TITANIUM_STABLE.get())
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('C', AshfallMachines.blocks("gtceu:nichrome_coil_block"))
                    .where('P', AshfallMachines.blocks("gtceu:tritanium_frame"))
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_stable_titanium"),
                    AshfallMachines.rl("gtceu:block/multiblock/naquadah_extractor")));
    }
}
