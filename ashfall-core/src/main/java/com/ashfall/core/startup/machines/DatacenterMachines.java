package com.ashfall.core.startup.machines;

import com.ashfall.core.datacenter.EvaporationTowerMachine;
import com.ashfall.core.datacenter.ServerRackAe2Machine;
import com.ashfall.core.datacenter.ServerRackMachine;
import com.ashfall.core.machine.AshfallMachineModels;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

/**
 * The data center (docs/datacenter.md): the Server Rack (one block; two stacked racks become a Tall Server Rack), the Coolant
 * Distribution Unit (2 x 2 x 1) and the Evaporation Tower (a 5 x 5 cooling tower of GregTech casings, 9 to 12 high, a rotor
 * holder in the roof). Behaviour: {@code com.ashfall.core.datacenter}. Layers bottom -&gt; top, rows front -&gt; back.
 */
public final class DatacenterMachines {

    private DatacenterMachines() {}

    /**
     * Makes the rack's machine. The AE2 version is built in a class of its own: where both versions are named in one method
     * (a conditional expression, or a lambda holding one), the JVM's verifier has to load {@link ServerRackAe2Machine} to check
     * it fits the common type, and that class's AE2 interfaces are missing without AE2, which stops the game at registration
     * (NoClassDefFoundError appeng/me/helpers/IGridConnectedBlockEntity) instead of falling back to the plain rack.
     */
    private static ServerRackMachine newRack(BlockEntityCreationInfo holder) {
        return GTCEu.Mods.isAE2Loaded() ? Ae2Racks.create(holder) : new ServerRackMachine(holder);
    }

    /** Only loaded (by the first call of {@link #create}) where AE2 is installed. */
    private static final class Ae2Racks {

        static ServerRackMachine create(BlockEntityCreationInfo holder) {
            return new ServerRackAe2Machine(holder);
        }
    }

    public static void register() {
        // The rack is a GTCEu machine on power (MV, EU in from every side but the front). Where AE2 is installed it is the AE2
        // version, a grid node with the Storage Bays' cells (it replaces the ME Drive).
        AshfallMachines.machine("server_rack", DatacenterMachines::newRack, b -> b
                .lang("Server Rack")
                .rotationState(RotationState.NON_Y_AXIS)
                .tooltips(AshfallMachines.lines("ashfall.server_rack.tooltip.", 6))
                // the block model follows the rack's place in a tall rack (two stacked racks) and its neighbours at the sides
                .modelProperty(ServerRackMachine.STACK, ServerRackMachine.Stack.SINGLE)
                .modelProperty(ServerRackMachine.CONNECT_W, false)
                .modelProperty(ServerRackMachine.CONNECT_E, false)
                .model(AshfallMachineModels.serverRack(AshfallMachines.rl("ashfall:block/server_rack")))
                .hasBER(true));

        // A cooling tower of GregTech's own casings, as GT builds its towers: a plinth, the filter casing as the air intake with
        // the controller in it, a band of clean casing where the hatches go, then the shell narrows to a waist (the repeatable
        // part, 1 to 4 layers: the player picks the height) and flares again, and a deck closes it with the rotor holder in its
        // middle. 5 x 5, 9 to 12 high. Rows front -> back, the controller in the front row of the intake.
        //   S controller   F Filter Casing (intake)   D Solid Steel Machine Casing (plinth, deck)   P the hatch band (clean casing)
        //   C Clean Casing (shell)   A air (the shaft)   R rotor holder
        AshfallMachines.multiblock("evaporation_tower", EvaporationTowerMachine::new, b -> b
                .lang("Evaporation Tower")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type(EvaporationTowerMachine.RECIPE_TYPE))
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT,
                    GTRecipeModifiers.BATCH_MODE)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:clean_machine_casing"))
                .tooltips(AshfallMachines.lines("ashfall.evaporation_tower.tooltip.", 5))
                .pattern(definition -> FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.BACK,
                        RelativeDirection.UP)
                    .aisle("DDDDD", "DDDDD", "DDDDD", "DDDDD", "DDDDD")
                    .aisle("FFSFF", "FAAAF", "FAAAF", "FAAAF", "FFFFF")
                    .aisle("PPPPP", "PAAAP", "PAAAP", "PAAAP", "PPPPP")
                    .aisle("CCCCC", "CAAAC", "CAAAC", "CAAAC", "CCCCC")
                    .aisle(" CCC ", "CAAAC", "CAAAC", "CAAAC", " CCC ")
                    .aisle("     ", " CCC ", " CAC ", " CCC ", "     ").setRepeatable(1, 4)
                    .aisle(" CCC ", "CAAAC", "CAAAC", "CAAAC", " CCC ")
                    .aisle("CCCCC", "CAAAC", "CAAAC", "CAAAC", "CCCCC")
                    .aisle("DDDDD", "DDDDD", "DDRDD", "DDDDD", "DDDDD")
                    .where('S', Predicates.controller(definition))
                    .where('A', Predicates.air())
                    .where('D', AshfallMachines.blocks("gtceu:solid_machine_casing"))
                    .where('R', Predicates.abilities(PartAbility.ROTOR_HOLDER).setMaxGlobalLimited(1, 1)
                        .and(AshfallMachines.blocks("gtceu:solid_machine_casing")))
                    .where('F', AshfallMachines.blocks("gtceu:filter_casing"))
                    .where('C', AshfallMachines.blocks("gtceu:clean_machine_casing"))
                    .where('P', AshfallMachines.blocks("gtceu:clean_machine_casing")
                        .and(hatches()))
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_clean_stainless_steel"),
                    AshfallMachines.rl("ashfall:block/multiblock/evaporation_tower")));
    }

    /** What the tower's hatch band takes besides its casing (maximums only). */
    private static com.gregtechceu.gtceu.api.multiblock.MultiPredicate hatches() {
        return Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1)
                .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                .and(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(1, 1))
                .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1));
    }
}
