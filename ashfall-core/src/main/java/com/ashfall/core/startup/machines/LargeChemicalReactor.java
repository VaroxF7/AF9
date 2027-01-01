package com.ashfall.core.startup.machines;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.multiblock.predicates.PredicateBuilder;
import com.gregtechceu.gtceu.api.multiblock.error.BlockMatchingError;
import net.minecraft.world.level.block.Block;
import com.gregtechceu.gtceu.api.multiblock.pattern.StructurePattern;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.registry.SlopeBlock;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.multiblock.pattern.BlockPattern;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.List;

/**
 * Ashfall - Large Chemical Reactor: a new structure for GT's multiblock, an 11 x 3 x 3 barrel (Janne's build, chemreac.nbt). Only the
 * structure changes: the machine, its recipes, fab modes, parallel and overclock rules stay GT's and Ashfall's, and the controller
 * keeps its Inert PTFE casing look. The original's minimum of 10 Inert PTFE casings stays, and so does the rule that the heating coil
 * (any type, as before) is only there for the structure: GT's LCR has no coil bonus.
 *
 *   x = 0     the Inconel 625 end plate (an H: a bar on each side, joined across the middle)
 *   x = 1     a ring of Inert PTFE casing
 *   x = 2..7  the barrel: a row of six heating coils down the middle, Inconel 718 casing round them, and Inconel 718 slopes in the
 *             four long corners (the chamfer of the original's framed slopes)
 *   x = 8     a ring of Inert PTFE casing
 *   x = 9     the controller in the front, PTFE pipe casings above and below the empty middle, casings round
 *   x = 10    the last ring of Inert PTFE casing
 * Hatches go in the Inert PTFE casings only, as before (energy, the recipe type's own item / fluid hatches, maintenance). The
 * slopes (ashfall:inconel_718_slope) match in any state, so they are placed like stairs; the preview shows them in the states of
 * the original build. Textures: tools/textures/lcr_casings.py.
 *
 * It runs after the registries are filled (FML load complete): the definition is GT's, {@link #postInit}.
 */
public final class LargeChemicalReactor {

    private LargeChemicalReactor() {}

    // aisles back -> front (the controller's last), each with its rows bottom -> top, 11 columns from the end plate (x = 0) to the
    // controller's end (x = 10). R Inconel 625 casing, X Inert PTFE casing, B Inconel 718 casing, C heating coil, the slopes
    // a (top, north) b (bottom, north) c (top, south) d (bottom, south),
    // P PTFE pipe casing, S controller, # air.
    private static final String[][] LCR_AISLES = {
        {"RXaaaaaaXXX", "RXBBBBBBXXX", "RXbbbbbbXXX"},
        {"#XBBBBBBXPX", "RXCCCCCCX#X", "#XBBBBBBXPX"},
        {"RXccccccXXX", "RXBBBBBBXSX", "RXddddddXXX"}
};


    /** A slope in any state; the preview shows it in the state of the original build (controller facing north). */
    private static MultiPredicate slope(Half half, Direction facing) {
        Block slope = AshfallMachines.block("ashfall:inconel_718_slope");
        return new PredicateBuilder("Inconel718Slope")
                .predicate(ctx -> ctx.state().is(slope))
                .errorFunction(ctx -> new BlockMatchingError(ctx.pos(), List.of(slope)))
                .states(slope.defaultBlockState().setValue(SlopeBlock.HALF, half).setValue(SlopeBlock.FACING, facing))
                .contents(builder -> builder.append("inconel_718_slope"))
                .toMultiPredicate();
    }

    /** Replaces the structure of {@code gtceu:large_chemical_reactor}; the machine and its recipes stay GT's. */
        public static void postInit() {
        try {
            MachineDefinition found = GTRegistries.MACHINES.getValue(Identifier.fromNamespaceAndPath("gtceu", "large_chemical_reactor"));
            MultiblockMachineDefinition lcr = (MultiblockMachineDefinition) found;

            lcr.replaceStructurePattern(MultiblockControllerMachine.DEFAULT_STRUCTURE, LargeChemicalReactor::pattern);
        } catch (Exception e) {
            AshfallCore.LOGGER.error("Ashfall Large Chemical Reactor: could not replace the structure", e);
        }
    }

    private static StructurePattern pattern(MultiblockMachineDefinition lcr) {
        // GT's own parts, as in the original: the casings (at least 10) take the hatches of the recipe types and a
        // maintenance hatch; the coil is any heating coil
        MultiPredicate casing = AshfallMachines.blocks("gtceu:inert_machine_casing").setMinGlobalLimited(10);
        MultiPredicate abilities = Predicates.autoAbilities(lcr.getRecipeTypes())
                .and(Predicates.autoAbilities(true, false, false));
        return AshfallMachines.aisles(FactoryBlockPattern.start(), LCR_AISLES)
                .where('S', Predicates.controller(lcr))
                .where('X', casing.and(abilities))
                .where('R', AshfallMachines.blocks("ashfall:inconel_625_casing"))
                .where('B', AshfallMachines.blocks("ashfall:inconel_718_casing"))
                .where('a', slope(Half.TOP, Direction.NORTH))
                .where('b', slope(Half.BOTTOM, Direction.NORTH))
                .where('c', slope(Half.TOP, Direction.SOUTH))
                .where('d', slope(Half.BOTTOM, Direction.SOUTH))
                .where('P', AshfallMachines.blocks("gtceu:ptfe_pipe_casing"))
                .where('C', Predicates.heatingCoils())
                .where('#', Predicates.air())
                .build();
    }
}
