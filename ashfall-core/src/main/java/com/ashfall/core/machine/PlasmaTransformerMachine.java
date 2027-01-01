package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;

/**
 * The Plasma Transformer (structure and recipe type in
 * {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/PlasmaTransformer.java}): condenses superstate plasmas to
 * solid plates at XPS (Star Matter Plasma Steel for the NVM boards). Plain GT behaviour; the
 * DTPF forges the superstate, this condenses it.
 */
public class PlasmaTransformerMachine extends AshfallMultiblock {

    public PlasmaTransformerMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }
}
