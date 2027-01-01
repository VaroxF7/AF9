package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.VoidMinerMachine;
import net.minecraft.network.chat.Component;
import com.ashfall.core.machine.AmperageOverclock;
import com.ashfall.core.machine.VoidMinerMachineMK2;
import com.ashfall.core.machine.VoidMinerMachineMK3;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Void Miner modes: the miner's five areas as recipe types (the machine itself stays GT's: VoidMinerMachine
 * takes it over in ashfall-core). Recipes: server_scripts/mods/gtceu/miner.js. Modes 1-5: Overworld, Nether, End,
 * Asteroids, Moon; a programmed circuit picks the ore in the area. Drilling fluid in, tenfold raw ore out.
 *
 * MK2 and MK3 are Ashfall's own multiblocks, with the structures of GTNH's Void Miners (see the patterns below): every mode gets its own
 * recipe type again, suffixed _mk2 / _mk3 with the base type's settings, and the controllers are gtceu:void_miner_mk2
 * and gtceu:void_miner_mk3. Front textures:
 * gtceu:block/multiblock/void_miner_mk2 and .../void_miner_mk3 (kubejs assets, overlay_front*: GTNH's ore drill face).
 */
public final class VoidMining {

    private VoidMining() {}

    // MK2 and MK3 have the structures of GTNH's Void Miners (GT5-Unofficial, bwcrossmod.galacticgreg.MTEVoidMiners: the
    // ZPM miner's 9 x 13 x 8 tower and the UV miner's 9 x 16 x 9 one), in Ashfall's blocks: the mining casings and the
    // bolted casings of the originals (ashfall-core AshfallBlocks), GT frames for GTNH's (naquadah alloy; tritanium for the
    // adamantium). Transcribed by the tool that checked the block counts against the originals' tooltips. Aisles back ->
    // front (the controller's last), rows bottom -> top; a space is anything. The pillar up the middle is the mining pipe,
    // the four legs carry the hatches. Parts have a maximum only, never a required count (setMaxGlobalLimited(max,
    // preview count)); every variant takes drilling fluid, so IMPORT_FLUIDS stays open.
    // chars: S controller, A item pipe casing, B mining casing, C frame, D / E the two bolted casings, F a hatch spot
    private static final String[][] MK2_SHAPE = {
            {"   F F   ", "   F F   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"         ", "   B B   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"  CCCCC  ", "  CABAC  ", "  CABAC  ", "  CCCCC  ", "  C   C  ", "  C   C  ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"F C   C F", "FBA   ABF", "  A   A  ", "  CDADC  ", "   DCD   ", "    C    ", "    C    ", "    C    ", "    C    ", "         ", "         ", "         ", "         "},
            {"  C E C  ", "  B E B  ", "  B E B  ", "  CAEAC  ", "   CEC   ", "   CEC   ", "   CEC   ", "   CEC   ", "   CEC   ", "    C    ", "    C    ", "    C    ", "    C    "},
            {"F C   C F", "FBA   ABF", "  A   A  ", "  CDADC  ", "   DCD   ", "    C    ", "    C    ", "    C    ", "    C    ", "         ", "         ", "         ", "         "},
            {"  CCCCC  ", "  CABAC  ", "  CASAC  ", "  CCCCC  ", "  C   C  ", "  C   C  ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"   F F   ", "   F F   ", "   D D   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
        };

    private static final String[][] MK3_SHAPE = {
            {"   F F   ", "   F F   ", "   E E   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"  C   C  ", "         ", "   B B   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {" CCCCCCC ", "  CBBBC  ", "  CBBBC  ", "  CEEEC  ", "  C   C  ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"F C   C F", "F B   B F", "EBB   BBE", "  EAAAE  ", "   DDD   ", "   DCD   ", "   DCD   ", "   DCD   ", "   DCD   ", "    C    ", "    C    ", "    C    ", "         ", "         ", "         ", "         "},
            {"  C D C  ", "  B D B  ", "  B D B  ", "  EADAE  ", "   DDD   ", "   CDC   ", "   CDC   ", "   CDC   ", "   CDC   ", "   CDC   ", "   CDC   ", "   CDC   ", "    C    ", "    C    ", "    C    ", "    C    "},
            {"F C   C F", "F B   B F", "EBB   BBE", "  EAAAE  ", "   DDD   ", "   DCD   ", "   DCD   ", "   DCD   ", "   DCD   ", "    C    ", "    C    ", "    C    ", "         ", "         ", "         ", "         "},
            {" CCCCCCC ", "  CBBBC  ", "  CBSBC  ", "  CEEEC  ", "  C   C  ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"  C   C  ", "         ", "   B B   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
            {"   F F   ", "   F F   ", "   E E   ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         ", "         "},
        };

    private static Component[] tooltip(String miner) {
        Component[] lines = new Component[4];
        for (int i = 0; i < lines.length; i++) lines[i] = Component.translatable("ashfall." + miner + ".tooltip." + i);
        return lines;
    }

    public static void register() {
        // MK1: ATM9's own void miner (its startup script miner.js), registered here now: a 3 x 3 x 7 tower of
        // aluminium-tranquillite casing round a frame pillar; the casing is the hatch spot, with exactly one maintenance hatch
        AshfallMachines.multiblock("void_miner", VoidMinerMachine::new, b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("void_mining_overworld"),
                    AshfallMachines.type("void_mining_nether"),
                    AshfallMachines.type("void_mining_end"),
                    AshfallMachines.type("void_mining_asteroids"),
                    AshfallMachines.type("void_mining_moon"))
                // all three overclock the voltage of one amp (the MK2 and MK3 recipes draw 2 and 3 A)
                .recipeModifier(AmperageOverclock.OC)
                .tooltips(tooltip("void_miner"))
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:aluminium_tranquillite_casing"))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("XXX", "#F#", "#F#", "#F#", "###", "###", "###")
                    .aisle("XXX", "FCF", "FCF", "FCF", "#F#", "#F#", "#F#")
                    .aisle("XSX", "#F#", "#F#", "#F#", "###", "###", "###")
                    .where('S', Predicates.controller(definition))
                    .where('X', AshfallMachines.blocks("ashfall:aluminium_tranquillite_casing")
                        .and(Predicates.autoAbilities(definition.getRecipeTypes()))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setExactLimit(1)))
                    .where('C', AshfallMachines.blocks("ashfall:aluminium_tranquillite_casing"))
                    .where('F', AshfallMachines.blocks("gtceu:aluminium_tranquillite_frame"))
                    .where('#', Predicates.any())
                    .build())
                .workableCasingModel(AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_stable_titanium"),
                    AshfallMachines.rl("gtceu:block/multiblock/large_miner")));

        // MK2: twice the ore per run as the base miner, twice the power and the speed
        AshfallMachines.multiblock("void_miner_mk2", holder -> new VoidMinerMachineMK2(holder), b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("void_mining_overworld_mk2"),
                    AshfallMachines.type("void_mining_nether_mk2"),
                    AshfallMachines.type("void_mining_end_mk2"),
                    AshfallMachines.type("void_mining_asteroids_mk2"),
                    AshfallMachines.type("void_mining_moon_mk2"))
                .recipeModifier(AmperageOverclock.OC)
                .tooltips(tooltip("void_miner_mk2"))
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:mining_black_plutonium_casing"))
                .pattern(definition -> AshfallMachines.aisles(FactoryBlockPattern.start(), MK2_SHAPE)
                    .where('S', Predicates.controller(definition))
                    .where(' ', Predicates.any())
                    .where('A', AshfallMachines.blocks("ashfall:black_plutonium_item_pipe_casing"))
                    .where('B', AshfallMachines.blocks("ashfall:mining_black_plutonium_casing"))
                    .where('C', AshfallMachines.blocks("gtceu:naquadah_alloy_frame"))
                    .where('D', AshfallMachines.blocks("ashfall:bolted_naquadah_alloy_casing"))
                    .where('E', AshfallMachines.blocks("ashfall:rebolted_naquadah_alloy_casing"))
                    .where('F', AshfallMachines.blocks("ashfall:mining_black_plutonium_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(4, 2))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AshfallMachines.rl("ashfall:block/mining_black_plutonium_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/void_miner_mk2")));

        // MK3: three times the ore per run as the base miner, three times the power and the speed
        AshfallMachines.multiblock("void_miner_mk3", holder -> new VoidMinerMachineMK3(holder), b -> b
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("void_mining_overworld_mk3"),
                    AshfallMachines.type("void_mining_nether_mk3"),
                    AshfallMachines.type("void_mining_end_mk3"),
                    AshfallMachines.type("void_mining_asteroids_mk3"),
                    AshfallMachines.type("void_mining_moon_mk3"))
                .recipeModifier(AmperageOverclock.OC)
                .tooltips(tooltip("void_miner_mk3"))
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:mining_neutronium_casing"))
                .pattern(definition -> AshfallMachines.aisles(FactoryBlockPattern.start(), MK3_SHAPE)
                    .where('S', Predicates.controller(definition))
                    .where(' ', Predicates.any())
                    .where('A', AshfallMachines.blocks("ashfall:black_plutonium_item_pipe_casing"))
                    .where('B', AshfallMachines.blocks("ashfall:mining_neutronium_casing"))
                    .where('C', AshfallMachines.blocks("gtceu:tritanium_frame"))
                    .where('D', AshfallMachines.blocks("ashfall:rebolted_iridium_casing"))
                    .where('E', AshfallMachines.blocks("ashfall:bolted_iridium_casing"))
                    .where('F', AshfallMachines.blocks("ashfall:mining_neutronium_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(4, 2))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
                .workableCasingModel(AshfallMachines.rl("ashfall:block/mining_neutronium_casing"),
                    AshfallMachines.rl("gtceu:block/multiblock/void_miner_mk3")));
    }
}
