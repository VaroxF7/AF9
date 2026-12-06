package com.af9.core.startup.machines;

import com.af9.core.datacenter.CoolantDistributionUnitMachine;
import com.af9.core.datacenter.EvaporationTowerMachine;
import com.af9.core.datacenter.ServerRackAe2Machine;
import com.af9.core.datacenter.ServerRackMachine;
import com.af9.core.machine.AF9MachineModels;
import com.af9.core.startup.AF9Machines;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

/**
 * The data center (docs/datacenter.md): the Server Rack (one block; two stacked racks become a Tall Server Rack), the Coolant
 * Distribution Unit (2 x 2 x 1) and the Evaporation Tower (a 5 x 5 cooling tower of GregTech casings, 9 to 12 high, a rotor
 * holder in the roof). Behaviour: {@code com.af9.core.datacenter}. Layers bottom -&gt; top, rows front -&gt; back.
 */
public final class DatacenterMachines {

    private DatacenterMachines() {}

    public static void register() {
        // The rack is a GTCEu machine on power (MV, EU in from every side but the front). Where AE2 is installed it is the AE2
        // version, a grid node with the Storage Bays' cells (it replaces the ME Drive).
        AF9Machines.machine("server_rack", holder -> GTCEu.Mods.isAE2Loaded() ? new ServerRackAe2Machine(holder) :
                new ServerRackMachine(holder), b -> b
                .langValue("Server Rack")
                .rotationState(RotationState.NON_Y_AXIS)
                .tooltips(AF9Machines.lines("af9.server_rack.tooltip.", 6))
                // the block model follows the rack's place in a tall rack (two stacked racks) and its neighbours at the sides
                .modelProperty(ServerRackMachine.STACK, ServerRackMachine.Stack.SINGLE)
                .modelProperty(ServerRackMachine.CONNECT_W, false)
                .modelProperty(ServerRackMachine.CONNECT_E, false)
                .model(AF9MachineModels.serverRack(AF9Machines.rl("af9:block/server_rack")))
                .hasBER(true));

        // 2 x 2 x 1: the controller and three casings, one of them an energy hatch (the pumps)
        AF9Machines.multiblock("coolant_distribution_unit", CoolantDistributionUnitMachine::new, b -> b
                .langValue("Coolant Distribution Unit")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .appearanceBlock(AF9Machines.blockSupplier("gtceu:clean_machine_casing"))
                .tooltips(AF9Machines.lines("af9.coolant_distribution_unit.tooltip.", 4))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("SC", "CC")
                    .where('S', Predicates.controller(Predicates.blocks(definition.get())))
                    .where('C', AF9Machines.blocks("gtceu:clean_machine_casing")
                        .or(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AF9Machines.rl("gtceu:block/casings/solid/machine_casing_clean_stainless_steel"),
                    AF9Machines.rl("af9:block/multiblock/coolant_distribution_unit")));

        // A cooling tower of GregTech's own casings, as GT builds its towers: a plinth, the filter casing as the air intake with
        // the controller in it, a band of clean casing where the hatches go, then the shell narrows to a waist (the repeatable
        // part, 1 to 4 layers: the player picks the height) and flares again, and a deck closes it with the rotor holder in its
        // middle. 5 x 5, 9 to 12 high. Rows front -> back, the controller in the front row of the intake.
        //   S controller   F Filter Casing (intake)   D Solid Steel Machine Casing (plinth, deck)   P the hatch band (clean casing)
        //   C Clean Casing (shell)   A air (the shaft)   R rotor holder
        AF9Machines.multiblock("evaporation_tower", EvaporationTowerMachine::new, b -> b
                .langValue("Evaporation Tower")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AF9Machines.type(EvaporationTowerMachine.RECIPE_TYPE))
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(AF9Machines.blockSupplier("gtceu:clean_machine_casing"))
                .tooltips(AF9Machines.lines("af9.evaporation_tower.tooltip.", 5))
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
                    .where('S', Predicates.controller(Predicates.blocks(definition.get())))
                    .where('A', Predicates.air())
                    .where('D', AF9Machines.blocks("gtceu:solid_machine_casing"))
                    .where('R', Predicates.abilities(PartAbility.ROTOR_HOLDER).setMaxGlobalLimited(1, 1)
                        .or(AF9Machines.blocks("gtceu:solid_machine_casing")))
                    .where('F', AF9Machines.blocks("gtceu:filter_casing"))
                    .where('C', AF9Machines.blocks("gtceu:clean_machine_casing"))
                    .where('P', AF9Machines.blocks("gtceu:clean_machine_casing")
                        .or(hatches()))
                    .build())
                .workableCasingModel(AF9Machines.rl("gtceu:block/casings/solid/machine_casing_clean_stainless_steel"),
                    AF9Machines.rl("af9:block/multiblock/evaporation_tower")));
    }

    /** What the tower's hatch band takes besides its casing (maximums only). */
    private static com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate hatches() {
        return Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1)
                .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                .or(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(1, 1))
                .or(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                .or(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1));
    }
}
