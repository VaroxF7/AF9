package com.ashfall.core.startup.machines;

import com.gregtechceu.gtceu.api.multiblock.pattern.StructurePattern;
import com.ashfall.core.machine.AtmosphereRoomMachine;
import com.ashfall.core.startup.AshfallMachines;
import com.ashfall.core.startup.layout.AtmosphereLayout;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.multiblock.pattern.BlockPattern;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;


/**
 * Ashfall - Atmospheric Simulation Room: a pressure room after GT's Cleanroom that holds a Lunar
 * atmosphere anywhere. The controller in the ceiling centre houses the Atmospheric Simulator;
 * XPS and NVM circuits build in its lunar air. Recipes: server_scripts/mods/gtceu/atmospheric_simulation.js
 *
 * 31 x 6 x 31 room (a step past the cleanroom's 15 max), aisles back -&gt; front, rows bottom -&gt; top.
 * The middle is open air (Ashfall Core watches it for unsuited players); the controller sits
 * ceiling-centre, a 1 x 2 door stands front-bottom-centre. The pattern is generated below (like the
 * DTPF's cell function, in a loop: back wall closed, front wall with door, hollow middles).
 */
public final class AtmosphericSimulation {

    private AtmosphericSimulation() {}

    private static final String[][] SIM_AISLES = AtmosphereLayout.aisles(AtmosphereLayout.WIDTH, AtmosphereLayout.DEPTH);

    private static StructurePattern pattern(MultiblockMachineDefinition definition, String[][] aisles) {
        return AshfallMachines.aisles(FactoryBlockPattern.start(), aisles)
                .where('S', Predicates.controller(definition))
                .where('X', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get())
                    .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                    .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                    .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1, 1))
                    .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                    .and(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(1, 1))
                    .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                .where('G', AshfallMachines.blocks("gtceu:tempered_glass"))
                .where('#', Predicates.air())
                .build();
    }

    public static void register() {
        AshfallMachines.multiblock("atmospheric_simulation_room", holder -> new AtmosphereRoomMachine(holder), b -> b
                .lang("Atmospheric Simulation Room")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("atmospheric_simulation"))
                .recipeModifiers(GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(GTBlocks.CASING_STAINLESS_CLEAN)
                .tooltips(AshfallMachines.lines("ashfall.atmospheric_simulation_room.tooltip.", 4))
                .pattern(definition -> pattern(definition, SIM_AISLES))
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_clean_stainless_steel"),
                    AshfallMachines.rl("gtceu:block/multiblock/assembly_line")));
    }
}
