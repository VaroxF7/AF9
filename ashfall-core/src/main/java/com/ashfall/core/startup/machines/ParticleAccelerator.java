package com.ashfall.core.startup.machines;

import com.ashfall.core.common.AshfallModifiers;
import com.ashfall.core.common.AshfallSounds;
import com.ashfall.core.machine.AshfallMachineModels;
import com.ashfall.core.machine.AmperageOverclock;
import com.ashfall.core.machine.ParticleAcceleratorMachine;
import com.ashfall.core.machine.part.CoolantHatchPartMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;

/**
 * Ashfall - Particle Accelerator: a storage ring for the wafers beyond neutronium. Spec: docs/semiconductor-factory.md
 *
 * A ring 47 blocks across and 7 high, built after GTNH's Compact Fusion Computer (its layout, GT5-Unofficial
 * MTELargeFusionComputer): an empty beam tube inside a shell of Collision Containment Casing (the bending magnets; stainless steel
 * would not survive the collisions), four glass gates at the compass points braced by Collision Shield Casing; the
 * hatches go anywhere on the containment casing (and in the gates' glass spots). The magnets are cooled from
 * Coolant Hatches only (supercooled fluids, cryogenics.js). Three modes:
 *   neutron irradiation   protons on a beryllium spallation target; the neutron flux transmutes neutronium-doped
 *                         wafers into optically reflective wafers (the 20 nm substrate)
 *   heavy-ion collision   lead ions collide; the quark-gluon plasma is caught in magnetic (Penning) traps
 *   quark synthesis       quark-gluon plasma condenses into strange matter, and with strange matter into chromodynium,
 *                         the quark-level metal of the 1 nm wafers
 * Power: 2 energy hatches or 1 laser hatch at most, no parallel hatch, a perfect overclock. The magnetic field (min_field /
 * decay_rate in the recipes) is built by the hatches like the fusion reactors'; the empty tube is filled with Xenoxid gas.
 * Machine behaviour: Ashfall Core (ParticleAcceleratorMachine). Recipes: server_scripts/mods/gtceu/particle_accelerator.js
 */
public final class ParticleAccelerator {

    private ParticleAccelerator() {}

    private static final String[] RING_L0 = {
        "                                               ",
        "                                               ",
        "                    FCCCCCF                    ",
        "                    FCIBICF                    ",
        "                    FCCCCCF                    ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "  FFF                                     FFF  ",
        "  CCC                                     CCC  ",
        "  CIC                                     CIC  ",
        "  CBC                                     CBC  ",
        "  CIC                                     CIC  ",
        "  CCC                                     CCC  ",
        "  FFF                                     FFF  ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                                               ",
        "                    FCCCCCF                    ",
        "                    FCIBICF                    ",
        "                    FCCCCCF                    ",
        "                                               ",
        "                                               "};

    private static final String[] RING_L1 = {
        "                                               ",
        "                    FCBBBCF                    ",
        "                   CC     CC                   ",
        "                CCCCC     CCCCC                ",
        "              CCCCCCC     CCCCCCC              ",
        "            CCCCCCC FCBBBCF CCCCCCC            ",
        "           CCCCC               CCCCC           ",
        "          CCCC                   CCCC          ",
        "         CCC                       CCC         ",
        "        CCC                         CCC        ",
        "       CCC                           CCC       ",
        "      CCC                             CCC      ",
        "     CCC                               CCC     ",
        "     CCC                               CCC     ",
        "    CCC                                 CCC    ",
        "    CCC                                 CCC    ",
        "   CCC                                   CCC   ",
        "   CCC                                   CCC   ",
        "   CCC                                   CCC   ",
        "  CCC                                     CCC  ",
        " FCCCF                                   FCCCF ",
        " C   C                                   C   C ",
        " B   B                                   B   B ",
        " B   B                                   B   B ",
        " B   B                                   B   B ",
        " C   C                                   C   C ",
        " FCCCF                                   FCCCF ",
        "  CCC                                     CCC  ",
        "   CCC                                   CCC   ",
        "   CCC                                   CCC   ",
        "   CCC                                   CCC   ",
        "    CCC                                 CCC    ",
        "    CCC                                 CCC    ",
        "     CCC                               CCC     ",
        "     CCC                               CCC     ",
        "      CCC                             CCC      ",
        "       CCC                           CCC       ",
        "        CCC                         CCC        ",
        "         CCC                       CCC         ",
        "          CCCC                   CCCC          ",
        "           CCCCC               CCCCC           ",
        "            CCCCCCC FCBBBCF CCCCCCC            ",
        "              CCCCCCC     CCCCCCC              ",
        "                CCCCC     CCCCC                ",
        "                   CC     CC                   ",
        "                    FCBBBCF                    ",
        "                                               "};

    private static final String[] RING_L2 = {
        "                    FCCCCCF                    ",
        "                   CC     CC                   ",
        "                CCCCC     CCCCC                ",
        "              CCCCCHHHHHHHHHCCCCC              ",
        "            CCCCHHHCC     CCHHHCCCC            ",
        "           CCCHHCCCCC     CCCCCHHCCC           ",
        "          ECHHCCCCC FCCCCCF CCCCCHHCE          ",
        "         CCHCCCC               CCCCHCC         ",
        "        CCHCCC                   CCCHCC        ",
        "       CCHCE                       ECHCC       ",
        "      ECHCC                         CCHCE      ",
        "     CCHCE                           ECHCC     ",
        "    CCHCC                             CCHCC    ",
        "    CCHCC                             CCHCC    ",
        "   CCHCC                               CCHCC   ",
        "   CCHCC                               CCHCC   ",
        "  CCHCC                                 CCHCC  ",
        "  CCHCC                                 CCHCC  ",
        "  CCHCC                                 CCHCC  ",
        " CCHCC                                   CCHCC ",
        "FCCHCCF                                 FCCHCCF",
        "C  H  C                                 C  H  C",
        "C  H  C                                 C  H  C",
        "C  H  C                                 C  H  C",
        "C  H  C                                 C  H  C",
        "C  H  C                                 C  H  C",
        "FCCHCCF                                 FCCHCCF",
        " CCHCC                                   CCHCC ",
        "  CCHCC                                 CCHCC  ",
        "  CCHCC                                 CCHCC  ",
        "  CCHCC                                 CCHCC  ",
        "   CCHCC                               CCHCC   ",
        "   CCHCC                               CCHCC   ",
        "    CCHCC                             CCHCC    ",
        "    CCHCC                             CCHCC    ",
        "     CCHCE                           ECHCC     ",
        "      ECHCC                         CCHCE      ",
        "       CCHCE                       ECHCC       ",
        "        CCHCCC                   CCCHCC        ",
        "         CCHCCCC               CCCCHCC         ",
        "          ECHHCCCCC FCCCCCF CCCCCHHCE          ",
        "           CCCHHCCCCC     CCCCCHHCCC           ",
        "            CCCCHHHCC     CCHHHCCCC            ",
        "              CCCCCHHHHHHHHHCCCCC              ",
        "                CCCCC     CCCCC                ",
        "                   CC     CC                   ",
        "                    FCCCCCF                    "};

    private static final String[] RING_L3 = {
        "                    FCIBICF                    ",
        "                   CC     CC                   ",
        "                CCCHHHHHHHHHCCC                ",
        "              CCHHHHHHHHHHHHHHHCC              ",
        "            CCHHHHHHHHHHHHHHHHHHHCC            ",
        "           CHHHHHHHCC     CCHHHHHHHC           ",
        "          CHHHHHCCC FCIBICF CCCHHHHHC          ",
        "         CHHHHCC               CCHHHHC         ",
        "        CHHHCC                   CCHHHC        ",
        "       CHHHC                       CHHHC       ",
        "      CHHHC                         CHHHC      ",
        "     CHHHC                           CHHHC     ",
        "    CHHHC                             CHHHC    ",
        "    CHHHC                             CHHHC    ",
        "   CHHHC                               CHHHC   ",
        "   CHHHC                               CHHHC   ",
        "  CHHHC                                 CHHHC  ",
        "  CHHHC                                 CHHHC  ",
        "  CHHHC                                 CHHHC  ",
        " CHHHC                                   CHHHC ",
        "FCHHHCF                                 FCHHHCF",
        "C HHH C                                 C HHH C",
        "I HHH I                                 I HHH I",
        "B HHH B                                 B HHH B",
        "I HHH I                                 I HHH I",
        "C HHH C                                 C HHH C",
        "FCHHHCF                                 FCHHHCF",
        " CHHHC                                   CHHHC ",
        "  CHHHC                                 CHHHC  ",
        "  CHHHC                                 CHHHC  ",
        "  CHHHC                                 CHHHC  ",
        "   CHHHC                               CHHHC   ",
        "   CHHHC                               CHHHC   ",
        "    CHHHC                             CHHHC    ",
        "    CHHHC                             CHHHC    ",
        "     CHHHC                           CHHHC     ",
        "      CHHHC                         CHHHC      ",
        "       CHHHC                       CHHHC       ",
        "        CHHHCC                   CCHHHC        ",
        "         CHHHHCC               CCHHHHC         ",
        "          CHHHHHCCC FCIBICF CCCHHHHHC          ",
        "           CHHHHHHHCC     CCHHHHHHHC           ",
        "            CCHHHHHHHHHHHHHHHHHHHCC            ",
        "              CCHHHHHHHHHHHHHHHCC              ",
        "                CCCHHHHHHHHHCCC                ",
        "                   CC     CC                   ",
        "                    FCISICF                    "};

    public static void register() {
        // The ring, top views of its layers (GTNH's Compact Fusion Computer): rows north -> south, the controller in the
        // south gate's outer wall facing out. C Collision Containment Casing (the bending magnets), H the beam tube (air),
        // B fusion glass, F Collision Shield Casing (the gates' bracing); I a gate's glass spot and E a casing spot (GTNH's hatch and energy spots:
        // here, like every C, they take any part). The shell is a diamond around the magnets: 3 wide at y 1 and 5, 5 wide in
        // between.
        // y = 0 and 6
        // y = 1 and 5
        // y = 2 and 4
        // y = 3, the controller's layer

        AshfallMachines.multiblock("particle_accelerator", holder -> new ParticleAcceleratorMachine(holder), b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("neutron_irradiation"), AshfallMachines.type("ion_collision"),
                    AshfallMachines.type("quark_synthesis"))
                // POWER_GATE: only runs when the hatches supply the recipe's full EU/t; FIELD_GATE: the ring full of Xenoxid and
                // the magnetic field at the recipe's min_field; a PERFECT overclock by the hatches' voltage (the amps stay as
                // the recipe has them). No parallel: no parallel hatch in the pattern and no parallel modifier here.
                .recipeModifiers(AshfallModifiers.POWER_GATE, ParticleAcceleratorMachine.FIELD_GATE,
                    AmperageOverclock.PERFECT_OC)
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:collision_containment_casing"))
                .tooltips(AshfallMachines.lines("ashfall.particle_accelerator.tooltip.", 11))
                .pattern(definition -> {
                    // aisles north -> south (the controller's aisle last), rows bottom -> top: the layers mirror at y 3
                    var pattern = AshfallMachines.mirroredAisles(FactoryBlockPattern.start(), RING_L0, RING_L1, RING_L2, RING_L3);
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count)). One set of
                    // them for the whole ring, so the maximums count across it: on any containment casing, and in the gates'
                    // glass hatch spots
                    var parts = Predicates.abilities(CoolantHatchPartMachine.COOLANT_INPUT).setMaxGlobalLimited(2, 1)
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1))
                        // the Xenoxid hatch: a plain fluid input hatch (the coolant hatches only take supercooled fluids)
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(1, 1))
                        // power: 2 energy hatches at most, one laser hatch at most
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 2))
                        .and(Predicates.abilities(PartAbility.INPUT_LASER).setMaxGlobalLimited(1, 0));
                    return pattern
                        .where('S', Predicates.controller(definition))
                        .where('C', AshfallMachines.blocks("ashfall:collision_containment_casing").and(parts))
                        // the beam tube: empty, so the beam (the light ring) runs through it, seen through the gates' glass
                        .where('H', Predicates.air())
                        .where('B', AshfallMachines.blocks("gtceu:fusion_glass"))
                        .where('F', AshfallMachines.blocks("ashfall:collision_shield_casing"))
                        .where('I', AshfallMachines.blocks("gtceu:fusion_glass").and(parts))
                        .where('E', AshfallMachines.blocks("ashfall:collision_containment_casing").and(parts))
                        .where(' ', Predicates.any())
                        .build();
                })
                .workableCasingModel(AshfallMachines.rl("ashfall:block/collision_containment_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor"))
                // the same model plus the light ring, the beam: along the middle of the empty tube (it shows through the gates'
                // glass), no lightning; the numbers live in ashfall-core (RING_*): 23 behind the controller, radius 20, lying flat,
                // 2.5 out from the tube's inner face (where its sparks spit off)
                .model(AshfallMachineModels.workableCasingWithLightRing(
                    AshfallMachines.rl("ashfall:block/collision_containment_casing"), AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor"),
                    ParticleAcceleratorMachine.RING_UP, ParticleAcceleratorMachine.RING_BACK,
                    ParticleAcceleratorMachine.RING_RADIUS, ParticleAcceleratorMachine.RING_THICKNESS, "up", false,
                    ParticleAcceleratorMachine.RING_WALL))
                .hasBER(true));
    }
}
