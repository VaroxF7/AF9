package com.ashfall.terrain;

import net.minecraft.resources.ResourceKey;
import com.ashfall.terrain.registry.Props;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ColoredFallingBlock;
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
import com.ashfall.terrain.block.IcePlantBlock;
import com.ashfall.terrain.block.LooseRockBlock;
import com.ashfall.terrain.block.MossFringeBlock;
import com.ashfall.terrain.block.ShelfFungusBlock;

/**
 * Blocks of the ordinary caves ({@link com.ashfall.terrain.worldgen.TerraRockCaves}), beside the rock itself: for each of the 20 TFC rocks its gravel, its mossy cobble and loose
 * stones (TerraFirmaCraft's textures and stone models, EUPL-1.2, see CREDITS-textures.md), flowstone, and what grows there. Textures, models and states are written by
 * {@code tools/gen_rock_cave_assets.py}.
 */
public final class TerraRockCaveBlocks {

    private TerraRockCaveBlocks() {}

    /** Light of what glows in the rock caves: 9 and less, so the vibrant caverns' light can tell it from torches ({@code CaveAtmosphere}). */
    public static final int GLOWCAP_LIGHT = 8, BUTTONS_LIGHT = 5, THREADS_LIGHT = 5;

    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    /** rock name of {@link TerraRocks} to its gravel and mossy cobble */
    public static final Map<String, RegistryObject<Block>> GRAVEL = new LinkedHashMap<>(), MOSSY_COBBLE = new LinkedHashMap<>();
    /** rock name (also "stone" and "deepslate") to its loose stones */
    public static final Map<String, RegistryObject<Block>> LOOSE = new LinkedHashMap<>();

    static {
        for (String[] group : new String[][] {TerraRocks.IGNEOUS_INTRUSIVE, TerraRocks.IGNEOUS_EXTRUSIVE, TerraRocks.SEDIMENTARY, TerraRocks.METAMORPHIC}) {
            for (String rock : group) {
                GRAVEL.put(rock, block(rock + "_gravel", () -> new ColoredFallingBlock(new net.minecraft.util.ColorRGBA(-8356741), Props.of().mapColor(MapColor.STONE).strength(0.6F).sound(BlockSoundSets.GRAVEL))));
                MOSSY_COBBLE.put(rock, block(rock + "_mossy_cobble", () -> new Block(Props.of().mapColor(MapColor.STONE).requiresCorrectToolForDrops()
                        .strength(1.5F, 6.0F).sound(BlockSoundSets.STONE))));
                LOOSE.put(rock, loose(rock));
            }
        }
        LOOSE.put("stone", loose("stone"));
        LOOSE.put("deepslate", loose("deepslate"));
    }

    // ---- stone laid down by dripping water

    public static final RegistryObject<Block> FLOWSTONE = block("flowstone", () -> new Block(flowstone(MapColor.SAND)));
    /** The older heart of a flowstone. */
    public static final RegistryObject<Block> AMBER_FLOWSTONE = block("amber_flowstone", () -> new Block(flowstone(MapColor.TERRACOTTA_WHITE)));
    public static final RegistryObject<Block> BANDED_FLOWSTONE = block("banded_flowstone", () -> new Block(flowstone(MapColor.SAND)));
    public static final RegistryObject<Block> FLOWSTONE_SLAB = block("flowstone_slab", () -> new SlabBlock(flowstone(MapColor.SAND)));

    // ---- growths

    /** Mushrooms that glow, one block high or (tall) nearly two. */
    public static final RegistryObject<Block> GLOWCAP = block("glowcap", () -> new FrostPlumeBlock(plant(MapColor.WARPED_WART_BLOCK, BlockSoundSets.FUNGUS, GLOWCAP_LIGHT)));
    public static final RegistryObject<Block> GLOWCAP_BUTTONS = block("glowcap_buttons", () -> new IcePlantBlock(plant(MapColor.WARPED_WART_BLOCK, BlockSoundSets.FUNGUS,
            BUTTONS_LIGHT), 8.0D));
    /** The snares of glowworms, under limestone, marble and flowstone. */
    public static final RegistryObject<Block> GLOWWORM_THREADS = block("glowworm_threads", () -> new HangingIceBlock(plant(MapColor.WARPED_WART_BLOCK, BlockSoundSets.WEEPING_VINES,
            THREADS_LIGHT)));
    public static final RegistryObject<Block> CAVE_FERN = block("cave_fern", () -> new IcePlantBlock(plant(MapColor.PLANT, BlockSoundSets.GRASS, 0), 12.0D));
    public static final RegistryObject<Block> BEARD_MOSS = block("beard_moss", () -> new HangingIceBlock(plant(MapColor.PLANT, BlockSoundSets.HANGING_ROOTS, 0)));
    public static final RegistryObject<Block> SHELF_FUNGUS = block("shelf_fungus", () -> new ShelfFungusBlock(plant(MapColor.COLOR_ORANGE, BlockSoundSets.FUNGUS, 0)));
    /** No item: it comes and goes with the moss beside it. */
    public static final RegistryObject<Block> MOSS_FRINGE = TerraBlocks.BLOCKS.register("moss_fringe", () -> new MossFringeBlock(Props.of()
            .mapColor(MapColor.PLANT).replaceable().noCollision().instabreak().noLootTable().sound(BlockSoundSets.MOSS).pushReaction(PushReaction.POPPED),
            s -> s.is(Blocks.MOSS_BLOCK)));

    /** Yellow quartz of the deep, dark rock, in three sizes; it grows on any sturdy face. */
    public static final RegistryObject<Block> CITRINE = block("citrine_crystal", () -> new GlowCrystalBlock(15, 2, 0, crystal(9, BlockSoundSets.AMETHYST_CLUSTER)));
    public static final RegistryObject<Block> SMALL_CITRINE = block("small_citrine_crystal", () -> new GlowCrystalBlock(10, 3, 0, crystal(7, BlockSoundSets.MEDIUM_AMETHYST_BUD)));
    public static final RegistryObject<Block> CITRINE_SHARDS = block("citrine_shards", () -> new GlowCrystalBlock(5, 4, 0, crystal(5, BlockSoundSets.SMALL_AMETHYST_BUD)));

    private static BlockBehaviour.Properties flowstone(MapColor colour) {
        return Props.of().mapColor(colour).strength(1.5F, 6.0F).requiresCorrectToolForDrops().sound(BlockSoundSets.CALCITE);
    }

    private static BlockBehaviour.Properties crystal(int light, ResourceKey<BlockSoundSet> sound) {
        return Props.of().mapColor(MapColor.COLOR_YELLOW).forceSolidOn().noOcclusion().sound(sound).strength(1.0F).lightLevel(s -> light)
                .pushReaction(PushReaction.POPPED);
    }

    private static BlockBehaviour.Properties plant(MapColor colour, ResourceKey<BlockSoundSet> sound, int light) {
        return Props.of().mapColor(colour).noCollision().instabreak().sound(sound).lightLevel(s -> light).pushReaction(PushReaction.POPPED);
    }

    private static RegistryObject<Block> loose(String rock) {
        return block(rock + "_loose", () -> new LooseRockBlock(Props.of().mapColor(MapColor.STONE).noCollision().strength(0.05F).sound(BlockSoundSets.STONE)
                .pushReaction(PushReaction.POPPED)));
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        ITEMS.add(TerraBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), Props.blockItem())));
        return block;
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    // ---- the rocks of the caves

    /**
     * What goes with one natural rock.
     *
     * @param carbonate flowstone forms under it (vanilla's stone counts as one: a grey limestone)
     * @param mossy     null for rock that has none (deepslate)
     */
    public record Rock(String name, BlockState gravel, BlockState cobble, BlockState mossy, BlockState loose, boolean carbonate, boolean deep) {}

    private static final java.util.Set<String> CARBONATE = java.util.Set.of("limestone", "dolomite", "chalk", "marble");
    private static volatile Map<Block, Rock> rocks;

    /** The rock of a natural block, or null when it is none. */
    public static Rock rockOf(BlockState state) {
        Map<Block, Rock> m = rocks;
        if (m == null) {
            m = new HashMap<>();
            Rock stone = new Rock("stone", Blocks.GRAVEL.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), state("stone"),
                    true, false);
            Rock deep = new Rock("deepslate", Blocks.GRAVEL.defaultBlockState(), Blocks.COBBLED_DEEPSLATE.defaultBlockState(), null, state("deepslate"), false, true);
            m.put(Blocks.STONE, stone);
            m.put(Blocks.DEEPSLATE, deep);
            m.put(Blocks.TUFF, deep);
            for (String rock : GRAVEL.keySet()) {
                RegistryObject<Block> raw = TerraRocks.BLOCKS.get(rock);
                if (!raw.isPresent()) continue;
                Rock r = new Rock(rock, GRAVEL.get(rock).get().defaultBlockState(), TerraRocks.BLOCKS.get(rock + "_cobble").get().defaultBlockState(),
                        MOSSY_COBBLE.get(rock).get().defaultBlockState(), state(rock), CARBONATE.contains(rock), false);
                m.put(raw.get(), r);
                Block vanilla = switch (rock) {
                    case "granite" -> Blocks.GRANITE;
                    case "diorite" -> Blocks.DIORITE;
                    case "andesite" -> Blocks.ANDESITE;
                    default -> null;
                };
                if (vanilla != null) m.put(vanilla, r);
            }
            rocks = m;
        }
        return m.get(state.getBlock());
    }

    private static BlockState state(String rock) {
        RegistryObject<Block> b = LOOSE.get(rock);
        return b.isPresent() ? b.get().defaultBlockState() : null;
    }

    private static volatile java.util.Set<Block> materials;

    /** Any full block the dressing of the rock caves puts in place of the rock. */
    public static boolean isMaterial(BlockState s) {
        java.util.Set<Block> set = materials;
        if (set == null) {
            set = new java.util.HashSet<>(List.of(Blocks.MOSS_BLOCK, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.CALCITE));
            for (Map<String, RegistryObject<Block>> group : List.of(GRAVEL, MOSSY_COBBLE)) {
                for (RegistryObject<Block> b : group.values()) if (b.isPresent()) set.add(b.get());
            }
            for (String rock : GRAVEL.keySet()) {
                RegistryObject<Block> cobble = TerraRocks.BLOCKS.get(rock + "_cobble");
                if (cobble.isPresent()) set.add(cobble.get());
            }
            for (RegistryObject<Block> b : List.of(FLOWSTONE, AMBER_FLOWSTONE, BANDED_FLOWSTONE)) if (b.isPresent()) set.add(b.get());
            materials = set;
        }
        return set.contains(s.getBlock());
    }

    public static boolean isFlowstone(BlockState s) {
        return is(s, FLOWSTONE) || is(s, AMBER_FLOWSTONE) || is(s, BANDED_FLOWSTONE);
    }

    /** What the rock caves put into cave air beside the kinds {@link TerraIceCaveBlocks#isGrowth} knows: open space still. */
    public static boolean isGrowth(BlockState s) {
        Block b = s.getBlock();
        return b instanceof LooseRockBlock || b instanceof MossFringeBlock || b instanceof ShelfFungusBlock;
    }

    /** True for a state of the block; false while the blocks are not registered (unit tests). */
    public static boolean is(BlockState s, RegistryObject<Block> block) {
        return block.isPresent() && s.is(block.get());
    }
}
