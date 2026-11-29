package novigen.worldgen;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

/**
 * Off by default (start the game with {@code -Dnovigen.treeDiagnostics=true}): writes one line per generated chunk that holds Dynamic Trees to
 * the log, at three points of the decoration, with how many of the trees have no leaf at all. A tree that is already without leaves after the
 * biome features was made so by Dynamic Trees itself; one that loses them later was hit by one of Novigen's passes.
 */
final class NovigenTreeDiagnostics {
    private static final boolean ON = Boolean.getBoolean("novigen.treeDiagnostics");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_WOOD = 400;

    private NovigenTreeDiagnostics() {}

    static void check(WorldGenLevel level, ChunkPos chunkPos, String stage) {
        if (!ON || !NovigenDynamicTrees.isAvailable()) return;
        NovigenDynamicRoots.Kinds kinds = NovigenDynamicRoots.dynamicTrees();
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        NovigenSections roots = new NovigenSections(level, kinds::isRooty);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int trees = 0;
        int bare = 0;
        String firstBare = null;
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                for (int y = maxY - 2; y >= minY; y--) {
                    if (!roots.mayHold(x, y, z)) {
                        y &= ~15;
                        continue;
                    }
                    pos.set(x, y, z);
                    if (!kinds.isRooty(level.getBlockState(pos))) continue;
                    pos.set(x, y + 1, z);
                    if (!NovigenLeafSweep.isWood(level.getBlockState(pos))) continue;
                    trees++;
                    if (!hasLeaf(level, chunkPos, x, y + 1, z)) {
                        bare++;
                        if (firstBare == null) firstBare = x + " " + (y + 1) + " " + z;
                    }
                }
            }
        }
        if (trees > 0) {
            LOGGER.info("Novigen tree check [{}] chunk {} {}: {} trees, {} without a leaf{}", stage, chunkPos.x, chunkPos.z, trees, bare,
                    firstBare == null ? "" : " (first at " + firstBare + ")");
        }
    }

    /** Whether a leaf touches the wood connected to the trunk at (sx, sy, sz). */
    private static boolean hasLeaf(WorldGenLevel level, ChunkPos chunkPos, int sx, int sy, int sz) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList queue = new LongArrayList();
        long start = BlockPos.asLong(sx, sy, sz);
        seen.add(start);
        queue.add(start);
        for (int head = 0; head < queue.size() && queue.size() < MAX_WOOD; head++) {
            long cur = queue.getLong(head);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                        if (Math.abs((nx >> 4) - chunkPos.x) > 1 || Math.abs((nz >> 4) - chunkPos.z) > 1) continue;
                        p.set(nx, ny, nz);
                        BlockState s = level.getBlockState(p);
                        if (s.is(BlockTags.LEAVES)) return true;
                        if (NovigenLeafSweep.isWood(s) && seen.add(p.asLong())) queue.add(p.asLong());
                    }
                }
            }
        }
        return false;
    }
}
