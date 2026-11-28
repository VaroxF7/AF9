package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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

    /** removes a snow layer resting directly on {@code pos} (call after removing the block at pos) */
    static void clearAbove(WorldGenLevel level, BlockPos pos) {
        BlockPos up = pos.above();
        if (level.getBlockState(up).is(Blocks.SNOW)) {
            level.setBlock(up, Blocks.AIR.defaultBlockState(), 2);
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
