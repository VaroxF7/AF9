package com.gregtechceu.gtceu.api.machine.feature.multiblock;

import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableFluidTank;

/**
 * A fluid input part that can be switched to Auxiliary. An Auxiliary part feeds no recipe: a multiblock that has needs of
 * its own for a fluid takes it from the tanks of such parts.
 */
public interface IAuxiliaryFluidPart {

    /** Whether the part is an input set to Auxiliary. */
    boolean isAuxiliaryFluidInput();

    /** The tank the auxiliary fluid is drawn from. */
    NotifiableFluidTank getAuxiliaryTank();
}
