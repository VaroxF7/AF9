package com.ashfall.core.machine;

import com.ashfall.core.pattern.ChemicalPlantPipes;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;

/**
 * The Chemical Plant: a walk-through of real GT fluid pipes (a 6 x 6 x 4 structure, see {@link ChemicalPlantPipes}) that runs
 * the Chemical Reactor's and the Large Chemical Reactor's recipes. Once a second it marks the pipes of the structure and sets their
 * connections to the file's exact ones, so an auto-built plant forms without wrench work. The plant itself is
 * a plain GT electric multiblock.
 */
public class ChemicalPlantMachine extends AshfallMultiblock {

    private TickableSubscription repairSubs;

    public ChemicalPlantMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!isRemote()) repairSubs = subscribeServerTick(repairSubs, this::repairTick);
    }

    @Override
    public void onUnload() {
        super.onUnload();
        if (repairSubs != null) {
            repairSubs.unsubscribe();
            repairSubs = null;
        }
    }

    private void repairTick() {
        if (getOffsetTimer() % 20 != 0 || getLevel() == null) return;
        // formed or not: marks the pipes (GT would trim the connections toward casings and air) and sets their connections
        if (ChemicalPlantPipes.repair(getLevel(), getBlockPos(), getFrontFacing()) && !isFormed()) checkAndFormStructure();
    }
}
