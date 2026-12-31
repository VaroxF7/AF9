package com.ashfall.terrain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.RegistryObject;

import com.ashfall.terrain.block.IcePlantBlock;

/**
 * The rock of the Sand Swept Savanna's mesas, arches and desert rocks: six stones, each with stairs, slab and wall, slabs for the game's stones
 * that have none, and the dry tufts on them. The rocks themselves are
 * prefabs ({@link com.ashfall.terrain.worldgen.TerraSandSweptRocks}). Textures, models and states are written by {@code tools/gen_red_rock_assets.py}; no picture is copied.
 */
public final class TerraRedRocks {

    private TerraRedRocks() {}

    /** Block id (e.g. "red_rock", "red_rock_stairs") to its registry object. */
    public static final Map<String, RegistryObject<Block>> BLOCKS = new LinkedHashMap<>();
    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    public static final RegistryObject<Block> RED = stone("red_rock", MapColor.COLOR_ORANGE);
    public static final RegistryObject<Block> SPECKLED = stone("speckled_red_rock", MapColor.COLOR_ORANGE);
    public static final RegistryObject<Block> LAYERED = stone("layered_red_rock", MapColor.COLOR_ORANGE);
    public static final RegistryObject<Block> DARK = stone("dark_red_rock", MapColor.COLOR_BROWN);
    public static final RegistryObject<Block> DUSKY = stone("dusky_rock", MapColor.TERRACOTTA_WHITE);
    public static final RegistryObject<Block> PALE = stone("pale_rock", MapColor.SAND);

    /** Dry golden grass, and a pale thorny one; both also stand on bare rock. */
    public static final RegistryObject<Block> DRY_TUFT = block("dry_tuft", () -> new IcePlantBlock(tuft(MapColor.COLOR_YELLOW), 10.0D));
    public static final RegistryObject<Block> THORN_TUFT = block("thorn_tuft", () -> new IcePlantBlock(tuft(MapColor.COLOR_ORANGE), 9.0D));

    /** Stones of the game that the rock prefabs use and that have no slab of their own; with these the rocks step down by half a block in the same stone. */
    private static final String[] WITHOUT_SLAB = {"terracotta", "light_gray_terracotta", "white_terracotta", "brown_terracotta", "packed_mud", "dead_tube_coral_block", "dead_brain_coral_block",
            "dead_bubble_coral_block"};

    static {
        for (String stone : WITHOUT_SLAB) {
            block(stone + "_slab", () -> new SlabBlock(BlockBehaviour.Properties.copy(BuiltInRegistries.BLOCK.get(new ResourceLocation(stone)))));
        }
    }

    private static RegistryObject<Block> stone(String name, MapColor colour) {
        RegistryObject<Block> rock = block(name, () -> new Block(BlockBehaviour.Properties.of().mapColor(colour).requiresCorrectToolForDrops().strength(1.5F, 6.0F).sound(SoundType.STONE)));
        block(name + "_stairs", () -> new StairBlock(() -> rock.get().defaultBlockState(), BlockBehaviour.Properties.copy(rock.get())));
        block(name + "_slab", () -> new SlabBlock(BlockBehaviour.Properties.copy(rock.get())));
        block(name + "_wall", () -> new WallBlock(BlockBehaviour.Properties.copy(rock.get())));
        return rock;
    }

    private static BlockBehaviour.Properties tuft(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).replaceable().noCollission().instabreak().sound(SoundType.GRASS).offsetType(BlockBehaviour.OffsetType.XZ)
                .ignitedByLava().pushReaction(PushReaction.DESTROY);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        BLOCKS.put(name, block);
        ITEMS.add(TerraBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties())));
        return block;
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    /** The block's state, or {@code fallback} where the registry is not available (unit tests). */
    public static BlockState or(RegistryObject<Block> block, BlockState fallback) {
        try {
            return block.isPresent() ? block.get().defaultBlockState() : fallback;
        } catch (RuntimeException | LinkageError e) {
            return fallback;
        }
    }
}
