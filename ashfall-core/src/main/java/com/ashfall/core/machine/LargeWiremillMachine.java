package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;

/**
 * The Large Wiremill (gtceu:large_wiremill, GCYM's Large Wire Factory rebuilt): a plain GT electric multiblock running
 * the Wiremill's recipes (and its Spooling mode) with a wire drawing machine in the glass chamber that turns while a
 * recipe runs ({@link com.ashfall.core.client.render.WireDrawRender}). Only the formed / working state is read by the render.
 */
public class LargeWiremillMachine extends AshfallMultiblock implements IWiremillMachine {

    public LargeWiremillMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public boolean wiremillFormed() {
        return isFormed();
    }

    @Override
    public boolean wiremillRunning() {
        return isFormed() && getRecipeLogic().isWorking();
    }
}
