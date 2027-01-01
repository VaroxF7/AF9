package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;

/**
 * The Hyper-Intensity Laser Engraver (structure and recipes in KubeJS: {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/Hile.java}): GT's electric
 * multiblock that shows its laser, from the hatch on top down the glass shaft onto the plate, while it works.
 */
public class LaserEngraverMachine extends AshfallMultiblock implements ILaserEngraverMachine {

    public LaserEngraverMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public boolean beamOn() {
        return isFormed() && getRecipeLogic().isWorking();
    }
}
