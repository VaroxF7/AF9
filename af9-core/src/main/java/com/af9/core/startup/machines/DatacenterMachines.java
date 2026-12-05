package com.af9.core.startup.machines;

import com.af9.core.datacenter.CoolantDistributionUnitMachine;
import com.af9.core.datacenter.EvaporationTowerMachine;
import com.af9.core.datacenter.ServerRackMachine;
import com.af9.core.machine.AF9MachineModels;
import com.af9.core.startup.AF9Machines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

/**
 * The data center (docs/datacenter.md): the Server Rack and the Tall Server Rack (single blocks, modules slide into their
 * bays), the Coolant Distribution Unit (2 x 2 x 1) and the Evaporation Tower (3 x 3 x 4 and a rotor holder in the roof).
 * Behaviour: {@code com.af9.core.datacenter}. Rows bottom -&gt; top, aisles back -&gt; front.
 */
public final class DatacenterMachines {

    private DatacenterMachines() {}

    public static void register() {
        AF9Machines.machine("server_rack", holder -> new ServerRackMachine(holder, false), b -> b
                .langValue("Server Rack")
                .rotationState(RotationState.NON_Y_AXIS)
                .tooltips(AF9Machines.lines("af9.server_rack.tooltip.", 3))
                .model(AF9MachineModels.serverRack(AF9Machines.rl("af9:block/server_rack")))
                .hasBER(true));
        AF9Machines.machine("tall_server_rack", holder -> new ServerRackMachine(holder, true), b -> b
                .langValue("Tall Server Rack")
                .rotationState(RotationState.NON_Y_AXIS)
                .tooltips(AF9Machines.lines("af9.tall_server_rack.tooltip.", 3))
                .model(AF9MachineModels.serverRack(AF9Machines.rl("af9:block/tall_server_rack")))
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

        // 3 x 3 x 4: louvres at the foot, panels with the controller's window, a deck with the rotor holder in its middle
        AF9Machines.multiblock("evaporation_tower", EvaporationTowerMachine::new, b -> b
                .langValue("Evaporation Tower")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AF9Machines.type(EvaporationTowerMachine.RECIPE_TYPE))
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(AF9Machines.blockSupplier("af9:evaporation_casing"))
                .tooltips(AF9Machines.lines("af9.evaporation_tower.tooltip.", 5))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("VVV", "WWW", "WWW", "DDD")
                    .aisle("VVV", "WAW", "WAW", "DRD")
                    .aisle("VVV", "WSW", "WWW", "DDD")
                    .where('S', Predicates.controller(Predicates.blocks(definition.get())))
                    .where('A', Predicates.air())
                    .where('D', AF9Machines.blocks("af9:evaporation_deck"))
                    .where('R', Predicates.abilities(PartAbility.ROTOR_HOLDER).setMaxGlobalLimited(1, 1)
                        .or(AF9Machines.blocks("af9:evaporation_deck")))
                    .where('V', AF9Machines.blocks("af9:evaporation_vent")
                        .or(hatches()))
                    .where('W', AF9Machines.blocks("af9:evaporation_casing")
                        .or(hatches()))
                    .build())
                .workableCasingModel(AF9Machines.rl("af9:block/evaporation_casing"),
                    AF9Machines.rl("af9:block/multiblock/evaporation_tower")));
    }

    /** What the tower's foot and walls take besides their own blocks (maximums only). */
    private static com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate hatches() {
        return Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1)
                .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                .or(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(1, 1))
                .or(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                .or(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1));
    }
}
