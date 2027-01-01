package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.utils.GTUtil;

import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;

/**
 * The Industrial Cutting Machine (GTNH's cutting multiblock, GT5-Unofficial, LGPL-3.0): the Cutting Machine's and the
 * Lathe's recipes in a walk-in housing, with a big saw blade behind a glass window that spins while a recipe runs
 * ({@link com.ashfall.core.client.render.SawBladeRender}). A plain GT electric multiblock with GT's mode tab switching
 * cutter / lathe; the blade is only drawn from its formed / working state. GTNH picks the blade by the sawblade item
 * in the controller; here the blade follows the energy hatch's tier instead (the same four steps GTNH's sawblades limit
 * hatches to): up to LuV, UV, UEV, above.
 */
public class IndustrialCutterMachine extends AshfallMultiblock implements ISawMachine {

    @SyncToClient
    private int bladeTier;

    public IndustrialCutterMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        int tier = energyContainer == null ? 0 : GTUtil.getTierByVoltage(energyContainer.getInputVoltage());
        bladeTier = tier <= GTValues.LuV ? 0 : tier <= GTValues.UV ? 1 : tier <= GTValues.UEV ? 2 : 3;
    }

    @Override
    public boolean sawFormed() {
        return isFormed();
    }

    @Override
    public boolean sawSpinning() {
        return isFormed() && getRecipeLogic().isWorking();
    }

    @Override
    public int sawTier() {
        return bladeTier;
    }
}
