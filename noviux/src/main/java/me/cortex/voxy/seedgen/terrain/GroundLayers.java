package me.cortex.voxy.seedgen.terrain;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The smooth snow and sand layers novigen lays over the ground: one layer block of one to seven eighths on the ground block, or a whole snow or
 * sand block with a layer on top of it (the surface can lie up to a block and seven eighths over the ground block). {@code NovigenColumns.buildColumn}
 * builds them, but a column of spans ends at the ground block, so the far terrain showed only bare whole blocks and no layer at all. This adds them.
 */
final class GroundLayers {
    private GroundLayers() {}

    /**
     * How many blocks of layers stand directly over the ground, 0 to 4.
     *
     * @param states the block states of the column, bottom to top
     * @param from   the index of the first block over the ground block
     */
    static int count(BlockState[] states, int from) {
        if (from < 0 || from >= states.length) return 0;
        BlockState first = states[from];
        if (isLayer(first)) return 1;
        if (isWholeBlock(first)) {
            // up to three whole blocks (thick dune sand over a hollow), then at most one layer block on top
            int n = 1;
            while (n < 3 && from + n < states.length && isWholeBlock(states[from + n])) n++;
            return from + n < states.length && isLayer(states[from + n]) ? n + 1 : n;
        }
        return 0;
    }

    /**
     * Adds the layers of {@link #count} to the column, from {@code from} up, lit from above like every top surface.
     *
     * @return the index over the last layer (the new top of the column, {@code from} when there is none)
     */
    static int add(ColumnSpans column, BlockState[] states, int from, Holder<Biome> biome) {
        int n = count(states, from);
        for (int i = 0; i < n; i++) {
            BlockState state = states[from + i];
            column.add(from + i, from + i + 1, state, biome, state.getLightEmission(), 15);
        }
        return from + n;
    }

    private static boolean isLayer(BlockState state) {
        return state.is(Blocks.SNOW) || state.getBlock() instanceof novigen.block.SandLayerBlock;
    }

    private static boolean isWholeBlock(BlockState state) {
        return state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(net.minecraft.tags.BlockTags.SAND);
    }
}
