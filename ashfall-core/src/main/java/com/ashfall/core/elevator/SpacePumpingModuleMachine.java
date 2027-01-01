package com.ashfall.core.elevator;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;

/**
 * The Space Elevator's Pumping Module: a module of its own ({@link SpaceModuleMachine}) that stands in a module slot and pumps
 * a planet's fluid. One recipe a fluid ({@code gtceu:space_pumping}, 4A of UV, 1200 to 3600 seconds): the recipe is set in the
 * module (the Mining Drone of the planet's reach in its drone slot, and the programmed circuit that picks the n-th of that
 * drone's fluids, {@link PlanetCatalog#ofDrone}); the run is the tower's: it draws the tower's energy, hydrogen and coolant, only
 * starts while the tower is switched on, and the fluid goes to the fluid output hatches of the tower.
 * <p>
 * It counts as a MK-I module for the motors (any motors power it, as a slot among the others), and flies every drone.
 */
public class SpacePumpingModuleMachine extends SpaceModuleMachine {

    public SpacePumpingModuleMachine(BlockEntityCreationInfo holder) {
        super(holder, 1);
    }

    /** The tower's runtime is the module's: nothing starts while the tower is switched off. */
    @Override
    public long getAvailableEUt() {
        SpaceElevatorMachine parent = parent();
        return parent == null || !parent.isWorkingEnabled() ? 0 : super.getAvailableEUt();
    }
}
