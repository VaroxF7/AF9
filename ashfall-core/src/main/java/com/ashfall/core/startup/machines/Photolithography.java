package com.ashfall.core.startup.machines;

import com.gregtechceu.gtceu.api.multiblock.pattern.StructurePattern;
import com.ashfall.core.fiber.FiberLinkPortPartMachine;
import com.ashfall.core.machine.AshfallMachineModels;
import com.ashfall.core.machine.LithoMachine;
import com.ashfall.core.machine.OrbitalLithographyMachine;
import com.ashfall.core.machine.PhotolithographyLineMachine;
import com.ashfall.core.machine.PhotolithographyScannerMachine;
import com.ashfall.core.machine.part.AirConditioningHatchPartMachine;
import com.ashfall.core.machine.part.CoolantHatchPartMachine;
import com.ashfall.core.startup.AshfallMachines;
import com.ashfall.core.startup.layout.OrbitalMk2Layout;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.multiblock.pattern.BlockPattern;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Photolithography Line (Mk1), Photolithography Scanner (Mk2) and Orbital Lithography Station
 * Realistic lithography: a coater/developer track feeding a stepper. One exposure mode per wafer substrate (see
 * wafers.js): the Mk1 line prints 350, 200 and 100 nm, the Mk2 scanner 80 and 65 nm, the orbital station 50, 20, 7
 * and 1 nm (in orbit). A print is always GT's own chip wafer, more of them per blank on a higher substrate.
 * Each mode uses the light source its real node used and the resist made for that light:
 *   350 nm            mercury-lamp i-line 365 nm             DNQ-novolac resist
 *   200 nm            KrF excimer laser 248 nm               chemically amplified PHOST resist
 *   100, 80 nm        ArF excimer laser 193 nm (dry)         chemically amplified methacrylate resist
 *   65, 50 nm         ArF immersion (water under the lens)   same, + high-k gate from 50 nm
 *   20, 7 nm          EUV 13.5 nm (tin plasma), 7 nm high-NA metal-oxide (tin-oxo) EUV resist
 *   1 nm              X-ray free-electron laser, in orbit    dry resist cartridges (no spin coating without gravity)
 * The line (versions 1-3) and the scanner (versions 1-2) grow like the Assembly Line (longer projection lens, better
 * light source); a version runs the modes up to its own and runs lower ones faster and with fewer broken wafers.
 * Both machines keep an exposure vacuum (cleanliness 0-100): the pumps raise it while there is energy and no
 * maintenance problem, every finished wafer drops it by 10-15, and every print can break: the finer the node and the
 * dirtier the vacuum, the likelier. See LithoMachine in ashfall-core.
 * Recipes: server_scripts/mods/gtceu/photolithography.js. Controller behaviour: Ashfall Core (ashfall-core/).
 */
public final class Photolithography {

    private Photolithography() {}

    private static final String[][] ORBITAL_BASIC = {
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","        DDDDDDDDD        ","                         ","                         ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            ","         CCCCCCC         ","      DDDCCCCCCCDDD      ","         CCCCCCC         ","            C            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            ","       CC   C   CC       ","    DDDCC  FHF  CCDDD    ","       CC   C   CC       ","            C            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            ","     CC     C     CC     ","   DDCC    FHF    CCDD   ","     CC     C     CC     ","                         ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","    C       C       C    ","  DDC      FHF      CDD  ","    C               C    ","            L            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","   C        C        C   ","  DC       FHF       CD  ","   C                 C   ","            L            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","   C        C        C   "," DDC       FHF       CDD ","   C                 C   ","           LLL           ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","  C         C         C  "," DC        FHF        CD ","  C                   C  ","           LLL           ","            O            "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","  C         C         C  ","DDC        FHF        CDD","  C        F F        C  ","          LLLLL          ","            O            "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            "," C          C          C ","DC        HHHHH        CD"," C         F F         C ","         LLLLLLL         ","            O            "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","            A            ","            A            ","            A            ","            C            "," C         CCC         C ","DC       HHHHHHH       CD"," C         FFF         C ","        LLLLLLLLL        ","           OOO           "},
        {"                         ", "            A            ", "            A            ", "            A            ","            A            ", "           AAA           ","           AAA           ","           AA            ","            A            ","            A            ","           CBC           ","           CBC           ","           CBC           "," C        CCBCC        C ","DCFFFFFFFHHHHHHHFFFFFFFCD"," C      FFFF FFFF      C ","      LLLLLLLLLLLLL      ","          OOOOO          "},
        {"            A            ", "           AAA           ", "           AAA           ", "           AAA           ","           ABA           ", "           ABA           ","           ABA           ","           ABA           ","           ABA           ","          AABAA          ","          ABBBA          ","          ABBBA          "," CCC     CCBBBCC     CCC "," CCCCCCCCCCBBBCCCCCCCCCC ","DCHHHHHHHHHHHHHHHHHHHHHCD"," CCC       F F       CCC "," CC LLLLLLLLLLLLLLLLL CC ","       OOOOOKOOOOO       "},
        {"                         ", "            A            ", "            A            ", "            A            ","            A            ", "           AAA           ","           AAA           ","            AA           ","            A            ","            A            ","           CBC           ","           CBC           ","           CBC           "," C        CCBCC        C ","DCFFFFFFFHHHHHHHFFFFFFFCD"," C      FFFF FFFF      C ","      LLLLLLLLLLLLL      ","          OOOOO          "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","            A            ","            A            ","            A            ","            C            "," C         CCC         C ","DC       HHHHHHH       CD"," C         FFF         C ","        LLLLLLLLL        ","           OOO           "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            "," C          C          C ","DC        HHHHH        CD"," C         F F         C ","         LLLLLLL         ","            O            "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","  C         C         C  ","DDC        FHF        CDD","  C        F F        C  ","          LLLLL          ","            O            "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","  C         C         C  "," DC        FHF        CD ","  C                   C  ","           LLL           ","            O            "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","   C        C        C   "," DDC       FHF       CDD ","   C                 C   ","           LLL           ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","   C        C        C   ","  DC       FHF       CD  ","   C                 C   ","            L            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","    C       C       C    ","  DDC      FHF      CDD  ","    C               C    ","            L            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            ","     CC     C     CC     ","   DDCC    FHF    CCDD   ","     CC     C     CC     ","                         ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            ","       CC   C   CC       ","    DDDCC  FHF  CCDDD    ","       CC   C   CC       ","            C            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","            C            ","         CCCCCCC         ","      DDDCCCCCCCDDD      ","         CCCCCCC         ","            C            ","                         "},
        {"                         ", "                         ", "                         ", "                         ","                         ", "                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","                         ","        DDDDDDDDD        ","                         ","                         ","                         "}
    };

    /**
     * The station's pattern: the basic one from {@link #ORBITAL_BASIC}, the Array Mk2 from the generated slices (Janne's own
     * build, orbital.nbt, 1:1: a slim spire of superconducting coils and magnets standing through three rings (a big one in the
     * middle, a smaller one above and below, each with four spokes), a halo round the crown with four arms that fire their
     * lasers at the computer core under the controller, a collision chamber with a floating wafer and a deck round it, and the
     * plasma lance (drawn, not built) leaving the open foot; see {@link OrbitalMk2Layout}). 73 aisles, 99 rows, 73 characters;
     * the controller is the last row of the middle aisle's middle column; rows bottom -> top, levels below the controller count
     * d = 98 - row. The rings' numbers are ashfall-core's (OrbitalLithographyMachine.BANDS_MK2): keep them in step.
     */
    private static StructurePattern orbitalPattern(MultiblockMachineDefinition definition, String[][] slices, boolean mk2) {
        // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview)): the track
        // chemicals through fluid input hatches, the supercooled coolant through coolant hatches, computation
        // (7 and 1 nm) through a computation hatch and the 1 nm research through a data hatch. Every hatch goes
        // on the PTFE casings of the top deck and nowhere else.
        var energy = Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(3, 1);
        var laser = Predicates.abilities(PartAbility.INPUT_LASER).setMaxGlobalLimited(1, 1);
        var coolant = Predicates.abilities(CoolantHatchPartMachine.COOLANT_INPUT).setMaxGlobalLimited(2, 1);
        var computation = Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 1);
        var data = Predicates.abilities(PartAbility.DATA_ACCESS).setMaxGlobalLimited(1, 1);
        var optical = Predicates.abilities(PartAbility.OPTICAL_DATA_RECEPTION).setMaxGlobalLimited(1, 0);
        var fluids = Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(11, 1);
        var itemsIn = Predicates.abilities(PartAbility.IMPORT_ITEMS).setPreviewCount(1);
        var itemsOut = Predicates.abilities(PartAbility.EXPORT_ITEMS).setPreviewCount(1);
        var maintenance = Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1);
        var hatches = energy.and(laser).and(coolant).and(computation).and(data).and(optical).and(fluids).and(itemsIn).and(itemsOut)
            .and(maintenance);
        // the top deck: PTFE casings and every hatch; hatches go here and nowhere else
        // (the Mk2's hatches go on the nonconducting casing of the printing chamber's deck, 'O')
        var deck = AshfallMachines.blocks(mk2 ? "gtceu:nonconducting_casing" : "gtceu:inert_machine_casing").and(hatches);
        var pattern = AshfallMachines.aisles(FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.FRONT,
            RelativeDirection.UP), slices)
            .where('K', Predicates.controller(definition))
            .where('A', AshfallMachines.blocks("gtceu:hsse_frame"))
            .where('S', AshfallMachines.blocks("gtceu:superconducting_coil"))
            // the basic station's plasma-injection coils stay HSS-G (the Mk2 has none: its structure is Janne's build)
            .where('B', AshfallMachines.blocks("gtceu:hssg_coil_block"))
            // the Mk2's structure has casings of its own in place of GT's (OrbitalCasings): the Combined Structure Casing
            // for the Stress-Proof, the Truss ('D', inside of the rings' bands) and the Girder ('E', outside) for the Sturdy HSS-E
            .where('D', AshfallMachines.blocks(mk2 ? "ashfall:orbital_truss_casing" : "gtceu:sturdy_machine_casing"))
            .where('E', AshfallMachines.blocks(mk2 ? "ashfall:orbital_girder_casing" : "gtceu:sturdy_machine_casing"))
            .where('F', AshfallMachines.blocks(mk2 ? "gtceu:tungsten_carbide_frame" : "gtceu:hsss_frame"))
            // the Mk2 tower's magnet pillars and light seams (textures from Cosmic Frontiers)
            .where('M', AshfallMachines.blocks("ashfall:orbital_magnet_casing"))
            .where('N', AshfallMachines.blocks("ashfall:orbital_light_casing"))
            .where('H', AshfallMachines.blocks(mk2 ? "gtceu:atomic_casing" : "gtceu:shock_proof_cutting_casing"))
            .where('L', AshfallMachines.blocks(mk2 ? "ashfall:orbital_combined_structure_casing" : "gtceu:stress_proof_casing"))
            .where('Q', AshfallMachines.blocks("gtceu:inert_machine_casing"))
            // Y: the basic station's module slot is nothing (air); in the Mk2 a module slot of the Array Mk2: a module (any
            // type) or its casing; the station finds them when it forms (the module's own structure is a casing above and
            // below it, nonconducting casing here)
            .where('Y', mk2 ? OrbitalLithographyMachine.modules().and(AshfallMachines.blocks("gtceu:nonconducting_casing")) : Predicates.air())
            .where('C', AshfallMachines.blocks("gtceu:nonconducting_casing"))
            .where('O', deck)
            .where(' ', Predicates.any());
        if (mk2) {
            pattern = pattern.where('G', AshfallMachines.blocks("gtceu:fusion_glass"))
                .where('V', AshfallMachines.blocks("gtceu:heat_vent"))
                .where('T', AshfallMachines.blocks("gtceu:tungstensteel_turbine_casing"))
                .where('P', AshfallMachines.blocks("gtceu:computer_casing"))
                .where('g', AshfallMachines.blocks("gtceu:steel_frame", "create:metal_girder"))
                .where('n', AshfallMachines.blocks("gtceu:magnetic_neodymium_block"))
                .where('s', AshfallMachines.blocks("gtceu:magnetic_samarium_block"))
                // the collision chamber's four rotor holders: UV or better, the rotors in them are for show (ashfall-core)
                .where('R', OrbitalLithographyMachine.rotorHolders())
                // the wafer's cell: air, the floating wafer is drawn in it
                .where('#', Predicates.air());
        }
        return pattern.build();
    }

    public static void register() {
        AshfallMachines.multiblock("photolithography_line", holder -> new PhotolithographyLineMachine(holder), b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                // machine modes, in order; switched with GT's mode tab, the console's tiles show the active one
                .recipeTypes(AshfallMachines.type("lithography_350nm"), AshfallMachines.type("lithography_200nm"),
                    AshfallMachines.type("lithography_100nm"))
                // LITHO_GATE: only prints a mode the line's version allows, when the two energy hatches can supply its EU/t
                // STRIP_BROKEN: the chanced broken wafer is only for the recipe viewers, the break roll decides
                // Mk1: perfect overclocks and batch mode (GT's: once overclocked below 5 s, several prints in one run, each
                // rolling its own break), nothing else (no version speed-up, no parallel hatch). A print draws 1A of its mode's tier.
                .recipeModifiers(LithoMachine.LITHO_GATE, LithoMachine.STRIP_BROKEN,
                    GTRecipeModifiers.OC_PERFECT, GTRecipeModifiers.BATCH_MODE)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:plascrete"))
                .tooltips(AshfallMachines.lines("ashfall.photolithography_line.tooltip.", 17))
                // 3 wide x 3 high x 10-12 long, built from plascrete like a clean room. Aisles run from the front (controller)
                // to the back (light source): the controller has to come before the repeatable lens aisle, or GT's auto-build
                // (terminal) places the structure off the controller. Each aisle lists its rows bottom -> middle -> top.
                // Versions 1-3 like the Assembly Line's length: 3-5 projection-lens slices, and the light source must allow the
                // version (mercury lamp V1, KrF excimer laser V2, ArF excimer laser V3). One preview page each.
                .pattern(definition -> FactoryBlockPattern.start(RelativeDirection.LEFT, RelativeDirection.UP,
                    RelativeDirection.BACK)
                    // --- Coater / developer track ---
                    .aisle("III", "IMI", "CFC") // cassette station (wafers in and out) + controller
                    .aisle("CSC", "WXW", "FPF") // HMDS prime and spin coater
                    .aisle("CKC", "CHC", "FFF") // bake plates (soft bake, post-exposure bake, hard bake) and chill plate
                    .aisle("CSC", "WXW", "FPF") // developer: TMAH puddle and rinse
                    // --- Stepper (exposure tool) ---
                    .aisle("CRC", "WRW", "CCC") // wafer XY stage
                    .aisle("CCC", "WTW", "CCC").setRepeatable(3, 5) // projection lens: one slice per version + 2
                    .aisle("CCC", "CRC", "CCC") // reticle stage
                    .aisle("CCC", "CLC", "CCC") // light source / illuminator
                    .where('M', Predicates.controller(definition))
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count))
                    .where('I', AshfallMachines.blocks("gtceu:plascrete")
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1)))
                    .where('C', AshfallMachines.blocks("gtceu:plascrete")
                        // a print draws 1A of its mode's tier; the hatches' voltage decides the modes (a second hatch is allowed, not needed)
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 2))
                        // a computation hatch: the optical proximity correction's computation (an extra)
                        .and(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 0))
                        // air cooling: the hatches carry the print's heat (cooling units, see air_conditioning.js)
                        .and(Predicates.abilities(AirConditioningHatchPartMachine.AIR_CONDITIONING).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(8, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('F', AshfallMachines.blocks("ashfall:plascrete_filter_casing"))     // fan filter units
                    .where('R', AshfallMachines.blocks("gtceu:stainless_steel_gearbox"))      // robots and stages
                    .where('S', AshfallMachines.blocks("gtceu:steel_gearbox"))                // spin motors
                    .where('X', AshfallMachines.blocks("gtceu:solid_machine_casing"))         // process cups (MV: no PTFE yet)
                    .where('P', AshfallMachines.blocks("ashfall:plascrete_pipe_casing"))       // chemical dispense lines
                    .where('H', AshfallMachines.blocks("gtceu:cupronickel_coil_block"))       // hot plates
                    .where('K', AshfallMachines.blocks("gtceu:frostproof_machine_casing"))    // aluminium chill plates
                    .where('T', AshfallMachines.blocks("gtceu:tempered_glass"))               // lens elements
                    .where('W', AshfallMachines.blocks("gtceu:cleanroom_glass"))
                    .where('L', AshfallMachines.blocks("gtceu:purple_lamp")                   // mercury i-line lamp (V1)
                        .and(AshfallMachines.blocks("ashfall:krf_excimer_laser"))                 // V2
                        .and(AshfallMachines.blocks("ashfall:arf_excimer_laser")))                // V3
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/cleanroom/plascrete"),
                    AshfallMachines.rl("gtceu:block/multiblock/gcym/large_engraving_laser")));

        // Photolithography Scanner (Mk2): a step-and-scan tool for 80 and 65 nm, a cleanroom tube 3 x 3 of plascrete, 10
        // long at version 1 and 12 at version 2. Aisles front (controller) -> back, rows bottom -> top: the front with the
        // controller, a cap (a Plascrete Filter Casing over the tube), a window section (cleanroom glass on both sides,
        // stainless steel gearboxes over and under the tube: the wafer stages), the track (Plascrete Pipe Casings under the
        // tube, filter casings over it), the back window run (2 aisles a version: the lens slices), a cap and the back. The
        // tube stays empty. Its ArF excimer laser sits in a slot of its screen, not in the structure. Versions 1-2: 2-3
        // window sections of 4 cleanroom glass. Hatches go on any plascrete. Ashfall Core: PhotolithographyScannerMachine.

        AshfallMachines.multiblock("photolithography_scanner", holder -> new PhotolithographyScannerMachine(holder), b -> b
                .lang("Photolithography Scanner Mk2")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("lithography_80nm"), AshfallMachines.type("lithography_65nm"))
                // the line's modifiers, batch mode included
                .recipeModifiers(LithoMachine.LITHO_GATE, LithoMachine.STRIP_BROKEN,
                    PhotolithographyLineMachine.LITHO_VERSION, GTRecipeModifiers.OC_PERFECT, GTRecipeModifiers.BATCH_MODE)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:plascrete"))
                .tooltips(AshfallMachines.lines("ashfall.photolithography_scanner.tooltip.", 10))
                .pattern(definition -> FactoryBlockPattern.start(RelativeDirection.LEFT, RelativeDirection.UP,
                    RelativeDirection.BACK)
                    .aisle("CCC", "CMC", "CCC") // front with the controller
                    .aisle("CCC", "C#C", "CFC") // cap
                    .aisle("CGC", "W#W", "CGC") // front window section: the wafer stages
                    .aisle("CGC", "W#W", "CGC")
                    .aisle("CPC", "C#C", "CFC") // track: resist and developer lines under the tube
                    .aisle("CPC", "C#C", "CFC")
                    .aisle("CGC", "W#W", "CGC").setRepeatable(2, 4) // back window run: 2 aisles a version (the lens slices)
                    .aisle("CCC", "C#C", "CFC") // cap
                    .aisle("CCC", "CCC", "CCC") // back
                    .where('M', Predicates.controller(definition))
                    // parts have a maximum only, never a required count (setMaxGlobalLimited(max, preview count)); any
                    // plascrete of the shell may be one
                    .where('C', AshfallMachines.blocks("gtceu:plascrete")
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 2))
                        // a computation hatch: the optical proximity correction's computation (an extra)
                        .and(Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setMaxGlobalLimited(1, 0))
                        // air cooling: the hatches carry the print's heat (cooling units, see air_conditioning.js)
                        .and(Predicates.abilities(AirConditioningHatchPartMachine.AIR_CONDITIONING).setMaxGlobalLimited(2, 1))
                        // the fibre to its Logistics Hub (ashfall-core fiber): the hub's buses and hatches feed the scanner through it
                        .and(Predicates.abilities(FiberLinkPortPartMachine.FIBER_LINK).setMaxGlobalLimited(2, 0))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(9, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('F', AshfallMachines.blocks("ashfall:plascrete_filter_casing"))     // fan filter units
                    .where('G', AshfallMachines.blocks("gtceu:stainless_steel_gearbox"))      // wafer stages
                    .where('P', AshfallMachines.blocks("ashfall:plascrete_pipe_casing"))       // track lines
                    .where('W', AshfallMachines.blocks("gtceu:cleanroom_glass"))              // windows: the lens slices
                    .where('#', Predicates.air())                                        // the tube
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/cleanroom/plascrete"),
                    AshfallMachines.rl("gtceu:block/multiblock/gcym/large_engraving_laser")));

        // Orbital Lithography Station: a 25 x 25 platform, 18 high. The top deck of inert PTFE casing carries the
        // controller and the hatches; under it lie the stress-proof deck plate, the shock-proof exposure deck (cross
        // beams) in a ring of sturdy casing, non-conducting spokes and rims, HSS-S trusses, and the X-ray undulator mast:
        // an HSS-G coil column in HSS-E frames reaching 12 blocks down. Prints 50, 20, 7 and 1 nm, only in orbit
        // (ashfall-core OrbitalLithographyMachine). Pattern from the sol_array design, unchanged; rows bottom -> top.
        // While it prints, a light ring like GT's fusion ring glows just inside the rim, at the level of the exposure deck
        // (3 below the controller, radius 9.6: clear of the rim, it only crosses the four beams), in the node's colour.
        // The controller faces up out of the top deck (look down when you place it); the station turns with it in any
        // direction. The pattern is laid out for that: rows along the controller's front (up), aisles along its up; with
        // the controller facing up the blocks sit exactly where the old horizontal controller had them. Coolant: every
        // print draws a supercooled fluid through the coolant hatches (ashfall-core OrbitalLithographyMachine.COOLANT);
        // 7 and 1 nm draw computation (computation hatch) and need their research (data hatch). While switched on and
        // powered its magnetic field gives the space around it normal gravity (Ad Astra; ashfall-core OrbitalField).
        // Array Mk2 (extended, a screwdriver on the controller switches sizes like the Space Elevator's screen
        // switch): Janne's 73 x 99 x 73 spire with three spinning rings and a thruster lance below (above, ashfall-core BANDS_MK2). Only the Mk2 runs plasma atomic soldering (gtceu:plasma_soldering):
        // UHV+ circuits deposited ion-by-ion with plasma solder, in orbit.

        AshfallMachines.multiblock("orbital_lithography_station", holder -> new OrbitalLithographyMachine(holder), b -> b
                .rotationState(RotationState.ALL)
                .allowExtendedFacing(true)
                .recipeTypes(AshfallMachines.type("lithography_50nm"), AshfallMachines.type("lithography_20nm"),
                    AshfallMachines.type("lithography_7nm"), AshfallMachines.type("orbital_lithography"))
                // LITHO_GATE: only in orbit, with the recipe's full EU/t, a sealed vacuum and (researched prints) a data hatch;
                // STRIP_BROKEN: the break roll decides; COOLANT: adds the coolant (faster with a better one);
                // MK2_GATE: the Mk2's own types only in orbit on the Array Mk2 (extended) once its beams are
                // aligned (the 1 nm prints check the same in the station's own gate); FOCUS: the Mk2's focus bonus (shorter
                // runs; its break-chance share is in the station's machineBreakFactor); COILS: the Mk2's coil tier (shorter runs, less EU/t; break chance and focus in the station);
                // MODULES: the Array Mk2's modules (ashfall-core OrbitalModuleMachine: parallels as the energy allows, less EU/t, faster runs; the
                // coolant and everything else scale with the parallels, there is no parallel hatch); perfect overclocks (the machine caps them at UXV, ashfall-core
                // getOverclockTier); then batch mode (the console's switch; ashfall-core BATCH: a print overclocked below a minute
                // runs as a batch about a minute long, up to 64 prints, the coolant too).
                .recipeModifiers(LithoMachine.LITHO_GATE, LithoMachine.STRIP_BROKEN, OrbitalLithographyMachine.COOLANT,
                    OrbitalLithographyMachine.MK2_GATE, OrbitalLithographyMachine.FOCUS, OrbitalLithographyMachine.COILS,
                    OrbitalLithographyMachine.MODULES, GTRecipeModifiers.OC_PERFECT, OrbitalLithographyMachine.BATCH)
                .appearanceBlock(AshfallMachines.blockSupplier("gtceu:inert_machine_casing"))
                .tooltips(AshfallMachines.lines("ashfall.orbital_lithography_station.tooltip.", 37))
                .pattern(definition -> {
                    // GT asks for this once: both sizes are built, the extended one is the machine's own to switch to
                    OrbitalLithographyMachine.setExtendedPattern(orbitalPattern(definition, OrbitalMk2Layout.slices(), true));
                    return orbitalPattern(definition, ORBITAL_BASIC, false);
                })
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_inert_ptfe"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor"))
                // the same model plus the light ring: centre 3 behind the controller (below, as it faces up), radius 9.6
                // (the Array Mk2's three rings: ashfall-core reads them through ringSpecs), tube 0.25, lying across the
                // controller's front axis. The numbers live in ashfall-core (RING_*), which also burns whatever touches the lit
                // ring. Plasma soldering glows hotter (ringGlow 2, ashfall-core).
                .model(AshfallMachineModels.withOrbitalTower(AshfallMachineModels.workableCasingWithLightRing(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_inert_ptfe"),
                    AshfallMachines.rl("gtceu:block/multiblock/fusion_reactor"), OrbitalLithographyMachine.RING_UP,
                    OrbitalLithographyMachine.RING_BACK, OrbitalLithographyMachine.RING_RADIUS,
                    OrbitalLithographyMachine.RING_THICKNESS, "front")))
                .hasBER(true));
    }
}
