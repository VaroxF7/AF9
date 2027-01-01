package com.ashfall.core.registry;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.block.ActiveBlock;
import com.gregtechceu.gtceu.api.block.SimpleCoilType;
import com.gregtechceu.gtceu.api.block.property.GTBlockStateProperties;
import com.gregtechceu.gtceu.common.block.CoilBlock;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.function.Supplier;

/**
 * Ashfall's plain blocks: the casings and parts of its multiblocks' structures, and the Endion coils. They were KubeJS
 * blocks ({@code kubejs:<id>}) until Ashfall Core took the pack's registrations over; a world from before is remapped
 * ({@link AshfallRemaps}). All of them are metal or stone of strength 5, mined with a pickaxe, and drop themselves.
 * <p>
 * To add one: a line here, its name ({@code block.ashfall.<id>}) and tooltip lines ({@code block.ashfall.<id>.tooltip.<n>})
 * in the lang file, a block state, a block model and an item model ({@code assets/ashfall}), its texture (a
 * {@code _ctm} texture and an {@code .mcmeta} beside it for connected textures), a loot table
 * ({@code data/ashfall/loot_tables/blocks}) and a line in {@code data/minecraft/tags/blocks/mineable/pickaxe.json}; then
 * the dev run, which writes the linters' list of what is registered ({@code tools/lint/README.md}). A block with
 * behaviour of its own is registered where that is (Oil Regolith: {@link com.ashfall.core.space.AshfallSpace}). The blocks a
 * machine's logic names have a constant here.
 */
@SuppressWarnings("removal") // Identifier.fromNamespaceAndPath(ns, path) is the only constructor on 1.20.1
public final class AshfallBlocks {

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AshfallCore.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AshfallCore.MOD_ID);

    /** The motor tiers and the Mining Module tiers of the Space Elevator. */
    public static final int MOTORS = 5, MODULES = 3;
    /** The ids of those blocks: this and the tier ({@code ashfall:space_elevator_motor_mk3}). */
    public static final String MOTOR = "space_elevator_motor_mk", MODULE = "space_mining_module_mk";

    // ---- Photolithography: the light sources of the line's versions (the mercury lamp of version 1 is the purple
    // lamp): the KrF excimer laser allows version 2, the ArF excimer laser up to 6, the EUV source up to 8
    // (PhotolithographyLineMachine) ----
    public static final DeferredBlock<Block> KRF_EXCIMER_LASER = block("krf_excimer_laser", BlockSoundSets.METAL, 6F, 0, 0);
    public static final DeferredBlock<Block> ARF_EXCIMER_LASER = block("arf_excimer_laser", BlockSoundSets.METAL, 6F, 0, 0);
    /** Laser-produced plasma: CO2 laser pulses hit tin droplets, a multilayer collector mirror gathers the light. */
    public static final DeferredBlock<Block> EUV_LIGHT_SOURCE = block("euv_light_source", BlockSoundSets.METAL, 6F, 9, 0);
    /**
     * A fan filter unit in a plascrete frame, from MV parts: the lithography machines' ceiling. A GT cleanroom filter
     * as well ({@link com.ashfall.core.pattern.AshfallFilters}: ISO 5, like GT's Filter Casing).
     */
    public static final DeferredBlock<Block> PLASCRETE_FILTER_CASING = block("plascrete_filter_casing",
            BlockSoundSets.METAL, 6F, 0, 0);
    /** The cable on top of the Space Elevator's shaft. */
    public static final DeferredBlock<Block> SPACE_ELEVATOR_CABLE = block("space_elevator_cable", BlockSoundSets.METAL,
            12F, 7, 1);

    static {
        // ---- The Endion coils: usable wherever GT takes heating coils; Boule Melting gets its bonus from them
        // (BouleMelting reads the coil by these ids). Temperature, level, energy discount, tier ----
        coil("endion_coil_block", 8100, 8, 6, 5, "block/coils/endion_coil");
        coil("resonant_endion_coil_block", 12600, 16, 16, 8, "block/coils/resonant_endion_coil");

        // ---- Photolithography: the chemical lines of the MV machines (GT's PTFE Pipe Casing needs PTFE, which only
        // comes at HV) ----
        block("plascrete_pipe_casing", BlockSoundSets.METAL, 6F, 0, 0);

        // ---- Nuclear rework: the Extreme Reactors moderator block (docs/extreme-reactors.md), made of the graphite
        // moderators; the reactor's interior volume takes it as a solid moderator (config/extremereactors/modpack_api.json) ----
        block("nuclear_graphite_block", BlockSoundSets.STONE, 6F, 0, 1);

        // ---- Space Elevator: the blocks of the tower (GTNH's), the motors round the cable (all 88 of a tower are of
        // one tier, the elevator's), the Mining Modules in the module slots ----
        block("space_elevator_base_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("space_elevator_internal_structure", BlockSoundSets.METAL, 12F, 0, 0);
        block("ultra_high_strength_concrete_floor", BlockSoundSets.STONE, 12F, 0, 0);
        // ---- Void Miner MK1 / MK2 / MK3: GTNH's mining casings, item pipe casing and bolted casings of their structures ----
        // MK1 is built of aluminium-tranquillite (the MV bond-wire alloy): its casing, in void_mining.js
        block("aluminium_tranquillite_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("mining_black_plutonium_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("black_plutonium_item_pipe_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("bolted_naquadah_alloy_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("rebolted_naquadah_alloy_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("mining_neutronium_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("bolted_iridium_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("rebolted_iridium_casing", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Hyper-Intensity Laser Engraver: GTNH's Laser Containment Casing and the plate the beam lands on ----
        block("laser_containment_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("laser_resistant_plate", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Sanguinite Hearth: the casings with a 3D model of their own (tools/textures/hearth.py): pipes across a
        // recessed face, a truss in a frame ----
        block("hearth_pipe_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("hearth_support_casing", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Industrial Cutting Machine: the purple plated casing (tools/textures/cutter.py) ----
        block("cutter_casing", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Stainless Steel Firebox Casing: GT's firebox in the colours of the Clean Stainless Steel Casing; lit while its
        // machine runs (tools/textures/stainless_firebox.py) ----
        activeBlock("stainless_firebox_casing", BlockSoundSets.METAL, 12F);

        // ---- ME Resonance Fabricator: TFG's black PTFE casing and its AE2 casing (an active block: a glowing, animated
        // texture while the machine runs) ----
        block("ptfe_black_casing", BlockSoundSets.METAL, 6F, 0, 0);
        activeBlock("ae2_machine_casing", BlockSoundSets.METAL, 6F);

        // ---- Electric Implosion Compressor: the capacitor bank casing (tools/textures/electric_implosion.py) ----
        block("shock_capacitor_casing", BlockSoundSets.METAL, 12F, 0, 2);

        // ---- Particle Accelerator: the ring's shell and its gate bracing, blast-proof (tools/textures/particle_accelerator_casings.py) ----
        block("collision_containment_casing", BlockSoundSets.NETHERITE_BLOCK, 1200F, 0, 2);
        block("collision_shield_casing", BlockSoundSets.NETHERITE_BLOCK, 1200F, 0, 2);

        // ---- Water Filtration Plant: the filter strips of the basin floor (tools/textures/water_filter_casing.py) ----
        block("water_filter_casing", BlockSoundSets.METAL, 6F, 0, 2);

        // ---- Mk2 Orbital Array: the magnet pillars and light strips of the tower (textures from Cosmic Frontiers) ----
        block("orbital_magnet_casing", BlockSoundSets.METAL, 12F, 0, 0);
        // lit while the station works: brighter, and a glowing animated layer (orbital_casings.py)
        activeBlock("orbital_light_casing", BlockSoundSets.METAL, 12F, 7, 15);
        // the structure of the Array Mk2 itself: the casings that replace the Stress-Proof, Sturdy HSS-E and Inert PTFE ones
        // (textures: tools/textures/orbital_mk2_casings.py)
        block("orbital_combined_structure_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("orbital_truss_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("orbital_girder_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("orbital_deck_casing", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Planetary Satellite: the casing of GTNH's Planetary Gas Siphon, in the colours of Enriched Naquadah Trinium
        // Europium Duranide ----
        block("satellite_casing", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Dimensionally Transcendent Plasma Forge: GTNH's three casings of the original (textures from GT5-Unofficial,
        // tools/textures/dtpf_blocks.py) and two coils of its own, lit while the forge works. The coils are structure
        // blocks only (no heating coils: nothing else reads them) ----
        block("dtpf_transcendent_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("dtpf_injection_casing", BlockSoundSets.METAL, 12F, 0, 0);
        activeBlock("dtpf_bridge_casing", BlockSoundSets.METAL, 12F);
        // the casing of the hall's six module slots (Inconel 738; textures: tools/textures/dtpf_modules.py)
        block("dtpf_module_casing", BlockSoundSets.METAL, 12F, 0, 0);

        // ---- Large Chemical Reactor: the Inert PTFE casing in the colours of Inconel 625 (the end plate) and Inconel 718 (the
        // barrel), and the 718 slope that rounds the barrel's corners (textures: tools/textures/lcr_casings.py) ----
        block("inconel_625_casing", BlockSoundSets.METAL, 12F, 0, 0);
        block("inconel_718_casing", BlockSoundSets.METAL, 12F, 0, 0);
        slope("inconel_718_slope", BlockSoundSets.METAL, 12F);

        for (int tier = 1; tier <= MOTORS; tier++) block(MOTOR + tier, BlockSoundSets.METAL, 12F, 0, 2);
        // the Mining Modules are machines now (gtceu:space_mining_module_mk1 to mk3, SpaceModuleMachine)
    }

    private AshfallBlocks() {}

    private static BlockBehaviour.Properties properties(BlockBehaviour.Properties base, ResourceKey<BlockSoundSet> sound, float resistance,
            int light) {
        return base.strength(5F, resistance).sound(sound).requiresCorrectToolForDrops()
                .lightLevel(state -> light);
    }

    /** A block and its item; the item's tooltip has so many lines. */
    private static DeferredBlock<Block> block(String id, ResourceKey<BlockSoundSet> sound, float resistance, int light,
                                               int tooltipLines) {
        DeferredBlock<Block> block = BLOCKS.registerBlock(id, base -> new Block(properties(base, sound, resistance, light)));
        withItem(id, block, tooltipLines);
        return block;
    }

    /** A slope block ({@link SlopeBlock}) and its item. */
    private static void slope(String id, ResourceKey<BlockSoundSet> sound, float resistance) {
        DeferredBlock<Block> block = BLOCKS.registerBlock(id, base -> new SlopeBlock(properties(base, sound, resistance, 0)));
        withItem(id, block, 0);
    }

    /** A casing that lights up while its machine runs (GT switches the {@code active} state of every such block in a structure). */
    private static void activeBlock(String id, ResourceKey<BlockSoundSet> sound, float resistance) {
        activeBlock(id, sound, resistance, 0, 0);
    }

    /** The same, giving off light while it is idle and while it is active. */
    private static void activeBlock(String id, ResourceKey<BlockSoundSet> sound, float resistance, int idleLight, int activeLight) {
        DeferredBlock<Block> block = BLOCKS.registerBlock(id,
                base -> new ActiveBlock(properties(base, sound, resistance, 0)
                        .lightLevel(state -> state.getValue(GTBlockStateProperties.ACTIVE) ? activeLight : idleLight)));
        withItem(id, block, 0);
    }

    /**
     * A heating coil: GT's coil block with a coil type of its own, known to GT's coil predicate. The texture is the
     * coil's ({@code <texture>_bloom} glows on the working one); its wire is endionite.
     */
    private static void coil(String id, int temperature, int level, int energyDiscount, int tier, String texture) {
        SimpleCoilType type = new SimpleCoilType(id, temperature, level, energyDiscount, tier,
                AshfallMaterials.endionite(), Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, texture));
        DeferredBlock<CoilBlock> coil = BLOCKS.registerBlock(id,
                base -> new CoilBlock(properties(base, BlockSoundSets.METAL, 6F, 0), type));
        GTCEuAPI.HEATING_COILS.put(type, coil);
        withItem(id, coil, 0);
    }

    private static void withItem(String id, DeferredBlock<? extends Block> block, int tooltipLines) {
        ITEMS.registerItem(id, base -> new TooltipBlockItem(block.get(), base.useBlockDescriptionPrefix(), tooltipLines));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
    }
}
