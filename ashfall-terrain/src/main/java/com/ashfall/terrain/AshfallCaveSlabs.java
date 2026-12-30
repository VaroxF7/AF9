package com.ashfall.terrain;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * Ashfall Terrain's cave slabs: half-height versions of the natural cave materials (stone, deepslate, tuff, TFC rocks)
 * that {@link com.ashfall.terrain.worldgen.AshfallCaveSlabsGen} sets into steps of cave floors and ceilings so caves
 * are walkable without jumping. Registered as {@code ashfall_terrain:cave_<material>_slab}.
 */
public final class AshfallCaveSlabs {

    private AshfallCaveSlabs() {}

    /** vanilla cave materials: block id (minecraft namespace), whether a shovel digs it */
    public static final String[] VANILLA = {"stone", "deepslate", "tuff", "andesite", "diorite", "granite", "calcite", "dripstone_block", "dirt", "moss_block"};
    public static final String[] SHOVEL = {"dirt", "moss_block"};

    /** material name (e.g. "stone", "marble") to its slab */
    public static final Map<String, DeferredBlock<Block>> SLABS = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    private static void add(String material, boolean shovel) {
        String id = "cave_" + material + "_slab";
        DeferredBlock<Block> b = AshfallBlocks.BLOCKS.registerBlock(id, SlabBlock::new,
                () -> BlockBehaviour.Properties.of()
                        .mapColor(shovel ? MapColor.DIRT : MapColor.STONE)
                        .strength(shovel ? 0.6F : 1.5F, 6.0F)
                        .sound(shovel ? BlockSoundSets.GRAVEL : BlockSoundSets.STONE));
        SLABS.put(material, b);
        ITEMS.put(material, AshfallBlocks.ITEMS.registerItem(id, itemProps -> new BlockItem(b.get(), itemProps)));
    }

    static {
        for (String v : VANILLA) {
            add(v, Arrays.asList(SHOVEL).contains(v));
        }
        for (String[] group : new String[][] {AshfallRocks.IGNEOUS_INTRUSIVE, AshfallRocks.IGNEOUS_EXTRUSIVE, AshfallRocks.SEDIMENTARY, AshfallRocks.METAMORPHIC}) {
            for (String rock : group) {
                add("tfc_" + rock, false);
            }
        }
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    private static volatile Map<Block, Block> slabFor;

    /** The slab that goes with a full block (cave material), or null when the block has none. Built on first use, after registration. */
    public static Block slabOf(Block full) {
        Map<Block, Block> m = slabFor;
        if (m == null) {
            m = new HashMap<>();
            for (String v : VANILLA) {
                Block vb = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("minecraft", v)).orElse(null);
                if (vb != null && vb != Blocks.AIR && SLABS.get(v).isBound()) m.put(vb, SLABS.get(v).get());
            }
            for (Map.Entry<String, DeferredBlock<Block>> e : AshfallRocks.BLOCKS.entrySet()) {
                DeferredBlock<Block> slab = SLABS.get("tfc_" + e.getKey());
                if (slab != null && slab.isBound() && e.getValue().isBound()) m.put(e.getValue().get(), slab.get());
            }
            slabFor = m;
        }
        return m.get(full);
    }
}
