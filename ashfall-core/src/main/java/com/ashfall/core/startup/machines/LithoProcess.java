package com.ashfall.core.startup.machines;

import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - The lithography process around the print: wafer clean-up, the finer coatings.
 * The machines and their recipe types here; items, materials and behaviour: Ashfall Core (registry/AshfallItems,
 * registry/AshfallMaterials, LithoMachine); recipes: server_scripts/mods/gtceu/litho_process.js. Spec:
 * docs/semiconductor-factory.md §18
 *
 * ---- Coater Track ----
 * The spin-coat track in front of the exposure tool (a real fab's track does the coating and the developing; here the line
 * keeps the developing): HMDS prime, bottom anti-reflective coat, resist spun on, topcoat, soft bake. It turns a blank
 * wafer into the coated wafer of its node, and what it spins off is spent solvent. Plain GT machine logic, no Ashfall Core class.
 */
public final class LithoProcess {

    private LithoProcess() {}

    public static void register() {
        // 3 x 3 x 3, plascrete like the other lithography machines: the front with the controller, then the track itself
        // (the spin chuck, a gearbox on the floor, with the dispense lines over it and windows to the sides, around the one
        // air block the wafer rides in), then the back with the hotplate. Aisles front -> back, rows bottom -> top; hatches
        // on any plascrete.

        AshfallMachines.multiblock("wafer_coater", holder -> new WorkableElectricMultiblockMachine(holder), b -> b
                .lang("Coater Track")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("wafer_coating"))
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_NON_PERFECT)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:plascrete"))
                .tooltips(AshfallMachines.lines("ashfall.wafer_coater.tooltip.", 4))
                .pattern(definition -> FactoryBlockPattern.start(RelativeDirection.LEFT, RelativeDirection.UP,
                    RelativeDirection.BACK)
                    .aisle("CCC", "CMC", "CCC") // front with the controller
                    .aisle("FRF", "W#W", "CPC") // fan filters + spin chuck, the track, dispense lines
                    .aisle("CCC", "CHC", "CCC") // back with the hotplate
                    .where('M', Predicates.controller(definition))
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count))
                    .where('C', AshfallMachines.blocks("gtceu:plascrete")
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(6, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('P', AshfallMachines.blocks("ashfall:plascrete_pipe_casing"))       // chemical dispense lines
                    .where('F', AshfallMachines.blocks("ashfall:plascrete_filter_casing"))     // fan filter units
                    .where('R', AshfallMachines.blocks("gtceu:stainless_steel_gearbox"))      // spin chuck
                    .where('H', AshfallMachines.blocks("gtceu:heatproof_machine_casing"))     // hotplate
                    .where('W', AshfallMachines.blocks("gtceu:cleanroom_glass"))              // windows of the track
                    .where('#', Predicates.air())                                        // the track
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/cleanroom/plascrete"), AshfallMachines.rl("gtceu:block/multiblock/network_switch")));
    }
}
