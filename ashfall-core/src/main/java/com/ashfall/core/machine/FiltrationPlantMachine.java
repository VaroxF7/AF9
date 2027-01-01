package com.ashfall.core.machine;

import com.ashfall.core.startup.AshfallMachines;
import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import net.minecraft.resources.Identifier;

/**
 * The Water Filtration Plant (structure and recipe type in
 * {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/WaterFiltration.java}): an open stainless basin behind glass that
 * takes dirty water and filters it to distilled water, skimming the floating debris off the top.
 * <p>
 * GT's default multiblock behaviour; the visible basin (water, debris, skimmer arm) is
 * {@link com.ashfall.core.client.render.FiltrationBasinRender}, through {@link IFiltrationPlantMachine}.
 */
public class FiltrationPlantMachine extends AshfallMultiblock implements IFiltrationPlantMachine {

    /** The filtration recipe type (gtceu namespace). */
    public static final String RECIPE_TYPE = "water_filtration";

    public FiltrationPlantMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public boolean isBasinFormed() {
        return isFormed();
    }

    @Override
    public boolean isBasinActive() {
        return isFormed() && getRecipeLogic().isWorking();
    }

    @Override
    public float getBasinProgress(float partialTick) {
        if (!getRecipeLogic().isWorking()) return -1F;
        int duration = getRecipeLogic().getDuration();
        if (duration <= 0) return 0F;
        float p = (getRecipeLogic().getProgress() + partialTick) / duration;
        return Math.max(0F, Math.min(1F, p));
    }
}
