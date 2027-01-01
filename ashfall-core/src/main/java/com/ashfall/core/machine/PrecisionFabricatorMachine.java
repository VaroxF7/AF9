package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;

import org.jetbrains.annotations.NotNull;

/**
 * The High Temperature Precision Fabricator (TerraFirmaGreg's boule machine): GT's electric multiblock, a steel
 * firebox and gearbox hall with the Precision Fabricator Input and Output Ports as its only hatches. It batches its
 * crafts from the start (batch mode is the only way it runs: no parallel hatch) and overclocks perfectly; both
 * modifiers are set on the definition (ashfall-core/src/main/java/com/ashfall/core/startup/machines/PrecisionFabricator.java).
 */
public class PrecisionFabricatorMachine extends AshfallMultiblock {

    public PrecisionFabricatorMachine(BlockEntityCreationInfo holder) {
        super(holder);
        this.batchEnabled = true;
    }
}
