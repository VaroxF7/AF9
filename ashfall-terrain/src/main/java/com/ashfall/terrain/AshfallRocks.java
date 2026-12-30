package com.ashfall.terrain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * The 20 rock types of TerraFirmaCraft (EUPL-1.2) as blocks:
 * raw rock, cobble, smooth and bricks of each. Placed by {@link com.ashfall.terrain.worldgen.AshfallRockLayers} after the ores.
 */
public final class AshfallRocks {

    private AshfallRocks() {}

    public static final String[] IGNEOUS_INTRUSIVE = {"granite", "diorite", "gabbro"};
    public static final String[] IGNEOUS_EXTRUSIVE = {"rhyolite", "basalt", "andesite", "dacite"};
    public static final String[] SEDIMENTARY = {"shale", "claystone", "limestone", "conglomerate", "dolomite", "chert", "chalk"};
    public static final String[] METAMORPHIC = {"quartzite", "slate", "phyllite", "schist", "gneiss", "marble"};
    public static final String[] FORMS = {"", "_cobble", "_smooth", "_bricks"};

    /** Block id (e.g. "marble", "marble_cobble") to its deferred holder. */
    public static final Map<String, DeferredBlock<Block>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    private static void add(String id, Function<BlockBehaviour.Properties, Block> factory, Supplier<BlockBehaviour.Properties> props) {
        DeferredBlock<Block> b = AshfallBlocks.BLOCKS.registerBlock(id, factory, props);
        BLOCKS.put(id, b);
        ITEMS.put(id, AshfallBlocks.ITEMS.registerItem(id, itemProps -> new BlockItem(b.get(), itemProps)));
    }

    static {
        for (String[] group : new String[][] {IGNEOUS_INTRUSIVE, IGNEOUS_EXTRUSIVE, SEDIMENTARY, METAMORPHIC}) {
            for (String rock : group) {
                for (String form : FORMS) {
                    String id = rock + form;
                    float hardness = form.isEmpty() ? 1.8F : 1.5F;
                    DeferredBlock<Block> b = AshfallBlocks.BLOCKS.registerBlock(id, Block::new,
                            () -> BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.STONE)
                                    .requiresCorrectToolForDrops()
                                    .strength(hardness, 6.0F)
                                    .sound(BlockSoundSets.STONE));
                    BLOCKS.put(id, b);
                    ITEMS.put(id, AshfallBlocks.ITEMS.registerItem(id, itemProps -> new BlockItem(b.get(), itemProps)));
                    if (form.isEmpty()) continue; // stairs, slabs and walls for cobble, smooth and bricks
                    add(id + "_stairs", props -> new StairBlock(b.get().defaultBlockState(), props),
                            () -> BlockBehaviour.Properties.ofFullCopy(b.get()));
                    add(id + "_slab", SlabBlock::new,
                            () -> BlockBehaviour.Properties.ofFullCopy(b.get()));
                    add(id + "_wall", WallBlock::new,
                            () -> BlockBehaviour.Properties.ofFullCopy(b.get()));
                }
            }
        }
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    /** The raw block of a rock (id without form), or null when the registry is not available (unit tests). */
    public static BlockState raw(String rock) {
        try {
            DeferredBlock<Block> db = BLOCKS.get(rock);
            return db != null && db.isBound() ? db.get().defaultBlockState() : null;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
