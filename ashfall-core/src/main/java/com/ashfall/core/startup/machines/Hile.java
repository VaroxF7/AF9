package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.AshfallMachineModels;
import com.ashfall.core.machine.LaserEngraverMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - the Hyper-Intensity Laser Engraver (HILE), GTNH's Industrial Laser Engraver: a 5 x 5 x 5 engraver whose laser comes through a
 * glass shaft from the laser hatch at the top onto the plate at the bottom. It runs plasma atomic soldering (gtceu:plasma_soldering:
 * UHV+ circuits deposited ion-by-ion with plasma solder; recipes in server_scripts/mods/gtceu/solders.js) and takes over from
 * the Orbital Array Mk2, which no longer runs that type. Its UHV recipes draw 100 A of UHV: a laser target hatch carries that.
 * Spec: docs/solders.md
 *
 * The structure is GTNH's, block for block (MTEIndustrialLaserEngraver). Rows bottom -&gt; top, aisles back -&gt; front:
 *   S controller (front, bottom centre)   C Laser Containment Casing: any of them may be a hatch
 *   F tungstensteel frame   G glass (any of three tiers)   R Laser Resistant Plate   L laser target hatch (above the glass)
 */
public final class Hile {

    private Hile() {}

    private static final String[][] HILE_SHAPE = {
            {"CCCCC", "CCCCC", "CCCCC", "CCCCC", "CCCCC"},
            {"CCCCC", "C C C", "C C C", "C C C", "CCCCC"},
            {"CCCCC", "C   C", "F   F", "F   F", "FCCCF"},
            {"CCRCC", "C G C", "  G  ", "  G  ", " FLF "},
            {" CSC ", "     ", "     ", "     ", "  F  "},
    };

    public static void register() {
        AshfallMachines.multiblock("hyper_intensity_laser_engraver", holder -> new LaserEngraverMachine(holder), b -> b
                .lang("Hyper-Intensity Laser Engraver")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("plasma_soldering"))
                // a parallel hatch multiplies the runs; perfect overclocks
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:laser_containment_casing"))
                .tooltips(AshfallMachines.lines("ashfall.hile.tooltip.", 5))
                .pattern(definition -> {
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count))
                    var casing = AshfallMachines.blocks("ashfall:laser_containment_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(4, 2))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(4, 2))
                        .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1));
                    var glass = AshfallMachines.blocks("gtceu:tempered_glass")
                        .and(AshfallMachines.blocks("gtceu:laminated_glass"))
                        .and(AshfallMachines.blocks("gtceu:fusion_glass"));
                    var pattern = AshfallMachines.aisles(FactoryBlockPattern.start(), HILE_SHAPE);
                    return pattern
                        .where('S', Predicates.controller(definition))
                        .where(' ', Predicates.any())
                        .where('C', casing)
                        .where('F', AshfallMachines.blocks("gtceu:tungsten_steel_frame"))
                        .where('G', glass)
                        .where('R', AshfallMachines.blocks("ashfall:laser_resistant_plate"))
                        .where('L', Predicates.abilities(PartAbility.INPUT_LASER).setMaxGlobalLimited(1, 1))
                        .build();
                })
                // the controller: GTNH's engraver face (kubejs assets, overlay_front*)
                // and its beam while it works: down the shaft one block behind the controller, from the plate (1 block above the
                // controller's floor) to the laser hatch's face (4); ashfall-core LaserEngraverRender
                .model(AshfallMachineModels.workableCasingWithLaserBeam(AshfallMachines.rl("ashfall:block/laser_containment_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/hile"), 1, 1, 4))
                .hasBER(true));
    }
}
