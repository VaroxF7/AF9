package com.ashfall.core.blast;

import com.ashfall.core.startup.MachineModes;
import com.ashfall.core.startup.RecipeLines;

import com.gregtechceu.gtceu.api.block.ICoilType;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;

import net.minecraft.network.chat.Component;


/**
 * Boule Melting: a second machine mode for GT's Electric Blast Furnace (recipe type gtceu:boule_melting, defined in
 * ashfall-core/src/main/java/com/ashfall/core/startup/AshfallRecipeTypes.java). The Czochralski pullers that grow the substrate boules: melt
 * charges, a seed crystal and a crucible, under a protective gas, at the EBF's coil temperature and overclocks.
 * <p>
 * The Endion coils give this mode a bonus (on top of their temperature): Endion Coil Blocks run it 25 % faster with up
 * to 2 parallels, Resonant Endion Coil Blocks twice as fast with up to 4 parallels.
 */
public final class BouleMelting {

    public static final String TYPE = "boule_melting";
    /** Coil type names = the coil blocks' registry paths ({@link com.ashfall.core.registry.AshfallBlocks}). */
    public static final String ENDION_COIL = "endion_coil_block";
    public static final String RESONANT_ENDION_COIL = "resonant_endion_coil_block";
    public static final double ENDION_DURATION = 0.75;
    public static final int ENDION_PARALLEL = 2;
    public static final double RESONANT_DURATION = 0.5;
    public static final int RESONANT_PARALLEL = 4;

    /** Endion coil bonus in boule melting; before GT's EBF overclock, so the overclock sees the parallel EU/t. */
    public static final RecipeModifier COIL_BONUS = (machine, recipe) -> {
        if (!isBouleMelting(recipe.recipeType) ||
                !(machine instanceof CoilWorkableElectricMultiblockMachine coilMachine)) {
            return ModifierFunction.IDENTITY;
        }
        ICoilType coil = coilMachine.getCoilType();
        double duration;
        int maxParallel;
        if (RESONANT_ENDION_COIL.equals(coil.getName())) {
            duration = RESONANT_DURATION;
            maxParallel = RESONANT_PARALLEL;
        } else if (ENDION_COIL.equals(coil.getName())) {
            duration = ENDION_DURATION;
            maxParallel = ENDION_PARALLEL;
        } else {
            return ModifierFunction.IDENTITY;
        }
        int parallels = ParallelLogic.getParallelAmount(machine, recipe, maxParallel);
        if (parallels <= 1) {
            return ModifierFunction.builder().durationMultiplier(duration).build();
        }
        return ModifierFunction.builder()
                .modifyAllContents(ContentModifier.multiplier(parallels))
                .eutMultiplier(parallels)
                .parallels(parallels)
                .durationMultiplier(duration)
                .build();
    };

    private BouleMelting() {}

    public static boolean isBouleMelting(GTRecipeType type) {
        return type != null && type.id.getNamespace().equals("gtceu") &&
                type.id.getPath().equals(TYPE);
    }

    /** Adds the mode and the coil bonus to GT's EBF, and the temperature to the mode's pages in the recipe viewer. */
    public static void install() {
        MultiblockMachineDefinition ebf = GTMultiMachines.ELECTRIC_BLAST_FURNACE.get();
        MachineModes.add(ebf, TYPE);
        MachineModes.modifyFirst(ebf, COIL_BONUS);
        RecipeLines.with(TYPE, boule -> {
            RecipeLines.add(boule, data -> Component.translatable("ashfall.recipe.boule_temperature", data.getIntOr("ebf_temp", 0)));
            RecipeLines.add(boule, data -> RecipeLines.coil(data.getIntOr("ebf_temp", 0)));
            RecipeLines.add(boule, "ashfall.recipe.boule_endion_bonus");
        });
    }
}
