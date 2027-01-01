package com.gregtechceu.gtceu.api.machine.feature.multiblock;

import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableEnergyContainer;

/**
 * An energy input part that can be switched to Auxiliary power. An Auxiliary part feeds no recipe: the multiblock draws
 * its auxiliary demand from every such part.
 */
public interface IAuxiliaryPowerPart {

    /** Whether the part is an input set to Auxiliary. */
    boolean isAuxiliaryInput();

    /** The buffer the auxiliary power is drawn from. */
    NotifiableEnergyContainer getAuxiliaryContainer();
}
