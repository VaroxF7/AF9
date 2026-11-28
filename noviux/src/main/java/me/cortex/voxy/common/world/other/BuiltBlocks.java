package me.cortex.voxy.common.world.other;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.regex.Pattern;

/**
 * Noviux: decides whether a block is something people build with (planks, bricks, glass, wool, machine casings, doors...) as opposed to terrain.
 * Used only by the LOD mipper, so a player base or a generated village keeps its own blocks in the coarser LOD levels instead of being
 * swallowed by the ground around it. Pure function of the block state, purely cosmetic, no world or server access.
 */
public final class BuiltBlocks {
    private BuiltBlocks() {}

    private static final Pattern BUILT = Pattern.compile(
            "plank|brick|glass|wool|concrete|stair|slab|wall|fence|door|casing|machine|polished|smooth_|cut_|chiseled|lantern|lamp|torch|bookshelf"
                    + "|crafting|furnace|chest|barrel|bed$|banner|pane|scaffold|pipe|cable|frame|cobblestone|hay_block|glazed|stripped_|block_of|storage|"
                    + "tile|plating|panel|hull|girder|truss|beam|pillar|mesh|grate|lectern|anvil|cauldron|campfire|bell|ladder|carpet|candle|"
                    + "mud_bricks|packed_mud|copper|iron_block|gold_block|diamond_block|emerald_block|netherite_block|lapis_block|redstone_block|coal_block");
    private static final Pattern NATURAL = Pattern.compile(
            "grass|dirt|sand|gravel|leaves|sapling|flower|vine|moss_block|mycelium|podzol|snow|ice$|coral|kelp|seagrass|lava|water");

    private static final Pattern ORE = Pattern.compile("(^|_)ore(_|$)|raw_.*_block");

    public static boolean isBuilt(BlockState state) {
        if (state.isAir()) return false;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOOL) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS)
                || state.is(BlockTags.WALLS) || state.is(BlockTags.FENCES) || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.BEDS) || state.is(BlockTags.BANNERS) || state.is(BlockTags.ALL_SIGNS) || state.is(BlockTags.CANDLES)
                || state.is(BlockTags.STONE_BRICKS) || state.is(BlockTags.WOOL_CARPETS)) {
            return true;
        }
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.BASE_STONE_NETHER) || state.is(BlockTags.SNOW) || state.is(BlockTags.ICE)) {
            return false;
        }
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (path.contains("ore") && ORE.matcher(path).find()) return false;
        if (NATURAL.matcher(path).find() && !BUILT.matcher(path).find()) return false;
        return BUILT.matcher(path).find();
    }
}
