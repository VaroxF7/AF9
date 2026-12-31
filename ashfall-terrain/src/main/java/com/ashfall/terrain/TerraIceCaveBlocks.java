package com.ashfall.terrain;

import net.minecraft.resources.ResourceKey;
import com.ashfall.terrain.registry.Props;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.block.FrostPlumeBlock;
import com.ashfall.terrain.block.GlowCrystalBlock;
import com.ashfall.terrain.block.HangingIceBlock;
import com.ashfall.terrain.block.IceEdge;
import com.ashfall.terrain.block.IceEdgedBlock;
import com.ashfall.terrain.block.IcePlantBlock;

/**
 * Blocks of the ice caves ({@link com.ashfall.terrain.worldgen.TerraIceCaverns}), modelled on real glacier caves: old blue ice under pale ice, walls scalloped by
 * wind and water, ash layers, hoar frost, dark rock and the gravel under the glacier; and what grows there: glowing crystals, frost plumes, icicles.
 * The ice does not melt beside torches. Only {@link #LAKE_ICE} is slippery. Textures, models and states are written by
 * {@code tools/gen_ice_cave_assets.py}.
 */
public final class TerraIceCaveBlocks {

    private TerraIceCaveBlocks() {}

    /** Light of the big, the middle and the smallest crystals. */
    public static final int BIG_GLOW = 9, MIDDLE_GLOW = 7, FAINT_GLOW = 5;

    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    // ---- ice and rock

    public static final RegistryObject<Block> GLACIER_ICE = block("glacier_ice", () -> new Block(ice(MapColor.ICE)));
    public static final RegistryObject<Block> DEEP_ICE = block("deep_ice", () -> new Block(ice(MapColor.COLOR_CYAN)));
    public static final RegistryObject<Block> SCALLOPED_ICE = block("scalloped_ice", () -> new Block(ice(MapColor.COLOR_CYAN)));
    public static final RegistryObject<Block> ASH_BANDED_ICE = block("ash_banded_ice", () -> new Block(ice(MapColor.ICE)));
    /** Frozen water: clear and slippery. */
    public static final RegistryObject<Block> LAKE_ICE = block("lake_ice", () -> new HalfTransparentBlock(ice(MapColor.COLOR_BLUE).friction(0.98F).noOcclusion()
            .isRedstoneConductor((s, l, p) -> false)));
    /** Hoar frost and packed snow. */
    public static final RegistryObject<Block> RIME = block("rime", () -> new Block(Props.of().mapColor(MapColor.SNOW).strength(0.4F)
            .sound(BlockSoundSets.SNOW)));
    public static final RegistryObject<Block> FROSTROCK = block("frostrock", () -> new IceEdgedBlock(rock(), TerraIceCaveBlocks::edgeOf));
    /** Frostrock with frost in its cracks, for the last blocks before the ice. */
    public static final RegistryObject<Block> RIMED_FROSTROCK = block("rimed_frostrock", () -> new IceEdgedBlock(rock(), TerraIceCaveBlocks::edgeOf));
    /** Pebbles frozen into grit: the ground a glacier slides over. */
    public static final RegistryObject<Block> GLACIAL_TILL = block("glacial_till", () -> new IceEdgedBlock(Props.of()
            .mapColor(MapColor.COLOR_GRAY).strength(0.7F).sound(BlockSoundSets.GRAVEL), TerraIceCaveBlocks::edgeOf));
    /** Light {@value #BIG_GLOW}: sits behind thin ice and shines through the gaps. */
    public static final RegistryObject<Block> GLOW_ICE = block("glow_ice", () -> new Block(ice(MapColor.DIAMOND).lightLevel(s -> BIG_GLOW)));

    public static final RegistryObject<Block> GLACIER_ICE_SLAB = block("glacier_ice_slab", () -> new SlabBlock(ice(MapColor.ICE)));
    public static final RegistryObject<Block> DEEP_ICE_SLAB = block("deep_ice_slab", () -> new SlabBlock(ice(MapColor.COLOR_CYAN)));
    public static final RegistryObject<Block> RIME_SLAB = block("rime_slab", () -> new SlabBlock(Props.of().mapColor(MapColor.SNOW)
            .strength(0.4F).sound(BlockSoundSets.SNOW)));
    public static final RegistryObject<Block> FROSTROCK_SLAB = block("frostrock_slab", () -> new SlabBlock(rock()));

    // ---- growths

    /** Glowing crystals in three sizes; they grow on any sturdy face. */
    public static final RegistryObject<Block> GLOW_CRYSTAL = block("glow_ice_crystal", () -> new GlowCrystalBlock(15, 2, 14,
            crystal(BIG_GLOW, BlockSoundSets.AMETHYST_CLUSTER)));
    public static final RegistryObject<Block> SMALL_CRYSTAL = block("small_glow_ice_crystal", () -> new GlowCrystalBlock(10, 3, 28,
            crystal(MIDDLE_GLOW, BlockSoundSets.MEDIUM_AMETHYST_BUD)));
    public static final RegistryObject<Block> CRYSTAL_SHARDS = block("glow_ice_shards", () -> new GlowCrystalBlock(5, 4, 60,
            crystal(FAINT_GLOW, BlockSoundSets.SMALL_AMETHYST_BUD)));
    /** Bent stalks with glowing bulbs, light 7 (the id is from its first look, small bells). */
    public static final RegistryObject<Block> GLOW_SPROUT = block("glimmerbell", () -> new IcePlantBlock(plant(7), 13.0D));
    public static final RegistryObject<Block> FROST_PLUME = block("frost_plume", () -> new FrostPlumeBlock(plant(0)));
    public static final RegistryObject<Block> ROSE_PLUME = block("rose_plume", () -> new FrostPlumeBlock(plant(0)));
    /** A low fan of hoar frost. */
    public static final RegistryObject<Block> FROST_FEATHER = block("frost_fern", () -> new IcePlantBlock(plant(0), 8.0D));
    public static final RegistryObject<Block> FROZEN_SHRUB = block("frozen_shrub", () -> new IcePlantBlock(plant(0).sound(BlockSoundSets.AZALEA), 15.0D));
    /** An ice stalagmite, stacked by dripping water. */
    public static final RegistryObject<Block> ICE_STUMP = block("ice_stump", () -> new IcePlantBlock(Props.of().mapColor(MapColor.ICE)
            .strength(0.5F).sound(BlockSoundSets.GLASS).noOcclusion().pushReaction(PushReaction.POPPED), 16.0D));
    public static final RegistryObject<Block> ICICLE_CURTAIN = block("icicle_curtain", () -> new HangingIceBlock(plant(0)));
    /** Long violet strands of frost under bare rock. */
    public static final RegistryObject<Block> FROSTBEARD = block("frostbeard", () -> new HangingIceBlock(plant(0)));

    private static BlockBehaviour.Properties ice(MapColor colour) {
        return Props.of().mapColor(colour).strength(0.6F).sound(BlockSoundSets.GLASS);
    }

    private static BlockBehaviour.Properties rock() {
        return Props.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F, 6.0F).requiresCorrectToolForDrops().sound(BlockSoundSets.DEEPSLATE);
    }

    private static BlockBehaviour.Properties crystal(int light, ResourceKey<BlockSoundSet> sound) {
        return Props.of().mapColor(MapColor.DIAMOND).forceSolidOn().noOcclusion().sound(sound).strength(1.0F).lightLevel(s -> light)
                .pushReaction(PushReaction.POPPED);
    }

    private static BlockBehaviour.Properties plant(int light) {
        return Props.of().mapColor(MapColor.ICE).noCollision().instabreak().sound(BlockSoundSets.GLASS).lightLevel(s -> light)
                .pushReaction(PushReaction.POPPED);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        ITEMS.add(TerraBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), Props.blockItem())));
        return block;
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    /** The torn edge a block draws over the rock beside it. */
    public static IceEdge edgeOf(BlockState neighbour) {
        if (is(neighbour, RIME)) return IceEdge.RIME;
        return isGlacierIce(neighbour) ? IceEdge.GLACIER : IceEdge.NONE;
    }

    /** Solid ice of the glacier (not the frozen water, not the rime). */
    public static boolean isGlacierIce(BlockState s) {
        return is(s, GLACIER_ICE) || is(s, DEEP_ICE) || is(s, SCALLOPED_ICE) || is(s, ASH_BANDED_ICE) || is(s, GLOW_ICE);
    }

    /** The rock and gravel the ice caves put over the natural rock. */
    public static boolean isGround(BlockState s) {
        return is(s, FROSTROCK) || is(s, RIMED_FROSTROCK) || is(s, GLACIAL_TILL);
    }

    /** Any full block the ice caves are made of. */
    public static boolean isMaterial(BlockState s) {
        return isGround(s) || isGlacierIce(s) || is(s, RIME) || is(s, LAKE_ICE);
    }

    /** Anything that grows in the ice caves. */
    public static boolean isGrowth(BlockState s) {
        Block b = s.getBlock();
        return b instanceof IcePlantBlock || b instanceof HangingIceBlock || b instanceof GlowCrystalBlock;
    }

    /** True for a state of the block; false while the blocks are not registered (unit tests). */
    public static boolean is(BlockState s, RegistryObject<Block> block) {
        return block.isPresent() && s.is(block.get());
    }

    /** True for the slabs of this class. */
    public static boolean isSlab(Block b) {
        return GLACIER_ICE_SLAB.isPresent() && (b == GLACIER_ICE_SLAB.get() || b == DEEP_ICE_SLAB.get() || b == RIME_SLAB.get() || b == FROSTROCK_SLAB.get());
    }

    /** The slab of an ice cave block, or null: only what makes a path has one. */
    public static Block slabOf(Block full) {
        if (!GLACIER_ICE.isPresent()) return null;
        if (full == GLACIER_ICE.get()) return GLACIER_ICE_SLAB.get();
        if (full == DEEP_ICE.get()) return DEEP_ICE_SLAB.get();
        if (full == RIME.get()) return RIME_SLAB.get();
        if (full == FROSTROCK.get() || full == RIMED_FROSTROCK.get()) return FROSTROCK_SLAB.get();
        return null;
    }
}
