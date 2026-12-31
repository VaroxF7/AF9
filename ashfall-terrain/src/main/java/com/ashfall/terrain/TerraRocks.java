package com.ashfall.terrain;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

/**
 * The 20 rock types of TerraFirmaCraft (EUPL-1.2, textures copied from TFC, see LICENSE-TFC-EUPL.txt) as blocks:
 * raw rock, cobble, smooth and bricks of each. Placed by {@link com.ashfall.terrain.worldgen.TerraRockLayers} after the ores.
 */
public final class TerraRocks {

    private TerraRocks() {}

    public static final String[] IGNEOUS_INTRUSIVE = {"granite", "diorite", "gabbro"};
    public static final String[] IGNEOUS_EXTRUSIVE = {"rhyolite", "basalt", "andesite", "dacite"};
    public static final String[] SEDIMENTARY = {"shale", "claystone", "limestone", "conglomerate", "dolomite", "chert", "chalk"};
    public static final String[] METAMORPHIC = {"quartzite", "slate", "phyllite", "schist", "gneiss", "marble"};
    public static final String[] FORMS = {"", "_cobble", "_smooth", "_bricks"};

    /** Block id (e.g. "marble", "marble_cobble") to its registry object. */
    public static final Map<String, RegistryObject<Block>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, RegistryObject<Item>> ITEMS = new LinkedHashMap<>();

    private static void add(String id, java.util.function.Supplier<Block> factory) {
        RegistryObject<Block> b = TerraBlocks.BLOCKS.register(id, factory);
        BLOCKS.put(id, b);
        ITEMS.put(id, TerraBlocks.ITEMS.register(id, () -> new BlockItem(b.get(), new Item.Properties())));
    }

    static {
        for (String[] group : new String[][] {IGNEOUS_INTRUSIVE, IGNEOUS_EXTRUSIVE, SEDIMENTARY, METAMORPHIC}) {
            for (String rock : group) {
                for (String form : FORMS) {
                    String id = rock + form;
                    float hardness = form.isEmpty() ? 1.8F : 1.5F;
                    RegistryObject<Block> b = TerraBlocks.BLOCKS.register(id, () -> new Block(BlockBehaviour.Properties.of()
                            .mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(hardness, 6.0F).sound(SoundType.STONE)));
                    BLOCKS.put(id, b);
                    ITEMS.put(id, TerraBlocks.ITEMS.register(id, () -> new BlockItem(b.get(), new Item.Properties())));
                    if (form.isEmpty()) continue; // stairs, slabs and walls for cobble, smooth and bricks
                    add(id + "_stairs", () -> new StairBlock(b.get().defaultBlockState(), BlockBehaviour.Properties.copy(b.get())));
                    add(id + "_slab", () -> new SlabBlock(BlockBehaviour.Properties.copy(b.get())));
                    add(id + "_wall", () -> new WallBlock(BlockBehaviour.Properties.copy(b.get())));
                }
            }
        }
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    /** The raw block of a rock (id without form), or null when the registry is not available (unit tests). */
    public static net.minecraft.world.level.block.state.BlockState raw(String rock) {
        try {
            RegistryObject<Block> ro = BLOCKS.get(rock);
            return ro != null && ro.isPresent() ? ro.get().defaultBlockState() : null;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
