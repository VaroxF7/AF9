package com.gregtechceu.gtceu.common.machine.multiblock.part;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.neoforged.neoforge.fluids.FluidInstance;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public class SteamHatchPartMachine extends FluidHatchPartMachine {

    public static final int INITIAL_TANK_CAPACITY = 64 * FluidInstance.BUCKET_VOLUME;

    public SteamHatchPartMachine(BlockEntityCreationInfo info) {
        super(info, 0, IO.IN, new NotifiableFluidTank(1, INITIAL_TANK_CAPACITY, IO.IN));

        tank.setFilter(fluidStack -> fluidStack.is(GTMaterials.Steam.getFluidTag()));
        circuitSlot.setEnabled(false);
    }

    // By returning false here, we don't allow shift-clicking
    // with a screwdriver to swap the IO, since this is a
    // hatch that only allows steam in, not
    // a steam version of an input/output hatch
    @Override
    public boolean swapIO() {
        return false;
    }

    @Override
    protected boolean supportsAuxiliary() {
        return false;
    }
}
