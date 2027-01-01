package com.gregtechceu.gtceu.common.machine.multiblock.part;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableComputationContainer;


import lombok.Getter;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public class OpticalComputationHatchMachine extends MultiblockPartMachine {

    @Getter
    private final boolean transmitter;

    protected NotifiableComputationContainer computationContainer;

    public OpticalComputationHatchMachine(BlockEntityCreationInfo info, boolean transmitter) {
        this(info, transmitter, new NotifiableComputationContainer(IO.IN, transmitter));
    }

    /** Ashfall: a hatch whose computation comes from somewhere else than the optical net. */
    protected OpticalComputationHatchMachine(BlockEntityCreationInfo info, boolean transmitter,
                                             NotifiableComputationContainer container) {
        super(info);
        this.transmitter = transmitter;
        this.computationContainer = attachTrait(container);
    }

    @Override
    public boolean canShared(MultiblockControllerMachine controller, String substructureName) {
        return false;
    }
}
