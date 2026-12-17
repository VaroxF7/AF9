package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Snow layers left floating where a tree was. The game's freeze pass (part of the biome decoration) covers canopies with snow layers; the
 * last Novigen passes ({@link NovigenTreeGuard}: trees on snowy peaks, {@link NovigenLeafSweep}: orphaned crowns) remove trees and leaves after
 * that, and the snow lying on them stayed in the air in the shape of the crown. Removing a leaf or log now also removes the snow layer on top
 * of it ({@link #clearAbove}), and a final pass over the chunk drops every snow layer with nothing solid under it (air, plants, water),
 * whatever left it there. Not vanilla's survival rule: that also rejects snow on ice, which Novigen's sea ice and icebergs carry on purpose.
 */
final class NovigenSnowCleanup {
    /** how far below the surface the final pass looks (canopies and overhangs; snow deeper down is under cover and never placed there) */
    private static final int DEPTH = 64;

    private NovigenSnowCleanup() {}

    /**
     * The smooth snow the surface rules lay on the ground of one chunk (a snow layer of two to seven eighths at the ground + 1, or a whole
     * block with a layer on top of it), taken before the biome features run and put back after them.
     *
     * <p>The game's own {@code freeze_top_layer} feature runs in every cold biome and replaces any snow layer under the sky with a one-layer snow,
     * so after the decoration pass every snowy column of the world was the same one eighth over a whole block and the smooth ramps the surface rules
     * had built were gone. The feature itself stays (it freezes water and snows the canopies and plain ground); only its overwrite of Novigen's
     * layers is undone, and only where the freeze left exactly its own one-layer snow on the same block as before, so a tree, a house, a plant or
     * a changed ground block keeps what the feature put there.
     */
    static final class Layers {
        private static final int NONE = Integer.MIN_VALUE;
        private final int minX;
        private final int minZ;
        private final int[] ground = new int[256];
        private final BlockState[] under = new BlockState[256];
        private final BlockState[] first = new BlockState[256];
        private final BlockState[] second = new BlockState[256];
        private boolean any;

        private Layers(int minX, int minZ) {
            this.minX = minX;
            this.minZ = minZ;
            java.util.Arrays.fill(this.ground, NONE);
        }

        /** whether a layer of two or more eighths was found (a one-layer snow is what the freeze makes anyway) */
        boolean isEmpty() {
            return !this.any;
        }
    }

    /** @param groundAt the ground height of a column of the chunk by its index {@code lx * 16 + lz}, as the surface rules had it */
    static Layers remember(ChunkAccess chunk, java.util.function.IntUnaryOperator groundAt) {
        ChunkPos pos = chunk.getPos();
        Layers layers = new Layers(pos.getMinBlockX(), pos.getMinBlockZ());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int minY = chunk.getMinBuildHeight();
        int maxY = chunk.getMaxBuildHeight() - 1;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int i = lx * 16 + lz;
                int g = groundAt.applyAsInt(i);
                if (g < minY || g + 2 > maxY) continue;
                BlockState a = chunk.getBlockState(at.set(layers.minX + lx, g + 1, layers.minZ + lz));
                BlockState b = chunk.getBlockState(at.set(layers.minX + lx, g + 2, layers.minZ + lz));
                boolean thick = a.is(Blocks.SNOW) && a.getValue(SnowLayerBlock.LAYERS) > 1;
                boolean thickTop = a.is(Blocks.SNOW_BLOCK) && b.is(Blocks.SNOW) && b.getValue(SnowLayerBlock.LAYERS) > 1;
                if (!thick && !thickTop) continue;
                layers.ground[i] = g;
                layers.under[i] = chunk.getBlockState(at.set(layers.minX + lx, g, layers.minZ + lz));
                layers.first[i] = a;
                layers.second[i] = b;
                layers.any = true;
            }
        }
        return layers;
    }

    /** puts back the layers {@link #remember} found where the freeze feature replaced them with its one-layer snow */
    static void restore(ChunkAccess chunk, Layers layers) {
        if (layers == null || layers.isEmpty()) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int i = lx * 16 + lz;
                int g = layers.ground[i];
                if (g == Layers.NONE) continue;
                int x = layers.minX + lx;
                int z = layers.minZ + lz;
                // from the bottom up, so a layer on a whole block is judged by the block that is under it now
                if (layers.first[i].is(Blocks.SNOW)) {
                    putBack(chunk, at.set(x, g + 1, z), layers.first[i], layers.under[i]);
                }
                if (layers.second[i].is(Blocks.SNOW)) {
                    putBack(chunk, at.set(x, g + 2, z), layers.second[i], layers.first[i]);
                }
            }
        }
    }

    private static void putBack(ChunkAccess chunk, BlockPos.MutableBlockPos pos, BlockState wanted, BlockState support) {
        BlockState now = chunk.getBlockState(pos);
        if (now == wanted || !now.is(Blocks.SNOW) || now.getValue(SnowLayerBlock.LAYERS) != 1) return;
        if (chunk.getBlockState(pos.below()) != support) return;
        chunk.setBlockState(pos, wanted, false);
    }

    /** removes a snow layer resting directly on {@code pos} (call after removing the block at pos) */
    static void clearAbove(WorldGenLevel level, BlockPos pos) {
        BlockPos up = pos.above();
        if (level.getBlockState(up).is(Blocks.SNOW)) {
            level.setBlock(up, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /**
     * Snow on the crowns of the trees in and around this chunk. The game's freeze pass runs once per chunk, when that chunk is decorated, and a
     * tree that grows over a chunk border afterwards (from the neighbour's decoration) never gets its snow: a crown was white in one chunk and bare
     * leaves in the next, cut off along the chunk line. Every chunk's last pass now lays a one-layer snow on the top leaf of each cold column
     * of its own chunk and the ring of chunks around it (the region it may write to), so whichever chunk finishes last covers the whole crown.
     */
    static void coverCanopies(WorldGenLevel level, ChunkPos chunkPos, int minY, int maxY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX() - 16; x <= chunkPos.getMaxBlockX() + 16; x++) {
            for (int z = chunkPos.getMinBlockZ() - 16; z <= chunkPos.getMaxBlockZ() + 16; z++) {
                int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                for (int y = Math.min(maxY - 1, ground + 40); y > ground; y--) {
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    if (s.isAir()) continue;
                    if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) {
                        above.set(x, y + 1, z);
                        if (level.getBlockState(above).isAir() && level.getBiome(above).value().shouldSnow(level, above)) {
                            level.setBlock(above, Blocks.SNOW.defaultBlockState(), 2);
                        }
                    }
                    break; // only the topmost solid block of the column
                }
            }
        }
    }

    /** drops the snow layers of this chunk that have nothing to stand on (no collision under them) */
    static void dropUnsupported(WorldGenLevel level, ChunkPos chunkPos) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        NovigenSections snow = new NovigenSections(level, state -> state.is(Blocks.SNOW));
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                for (int y = top; y >= Math.max(minY, top - DEPTH); y--) {
                    if (!snow.mayHold(x, y, z)) {
                        y &= ~15; // no snow layers in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    if (!s.is(Blocks.SNOW)) continue;
                    below.set(x, y - 1, z);
                    BlockState u = level.getBlockState(below);
                    //a one-layer snow and powder snow have no collision shape but are snow to rest on
                    if (!u.is(Blocks.SNOW) && !u.is(Blocks.POWDER_SNOW) && u.getCollisionShape(level, below).isEmpty()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }
    }
}
