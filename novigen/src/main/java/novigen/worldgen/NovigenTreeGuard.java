package novigen.worldgen;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Last line of defence for tree placement, whoever placed the tree (Novigen's own trees, Dynamic Trees, vanilla or Biomes O' Plenty
 * biome features, fallen logs): a tree must stand on soil. Any tree whose trunk base rests on bare stone, ore, gravel, snow or ice
 * high on a mountain, or any other non-soil block, is removed together with its crown. Log pillars without leaves (village
 * houses) are never touched. Runs just before the leaf sweep.
 */
final class NovigenTreeGuard {

    private static final int MAX_TRUNK = 900;
    private static final int MAX_LEAVES = 1600;

    private NovigenTreeGuard() {}

    static void sweep(WorldGenLevel level, ChunkPos chunkPos, int seaLevel) {
        sweep(level, chunkPos, seaLevel, NovigenDynamicRoots.dynamicTrees());
    }

    static void sweep(WorldGenLevel level, ChunkPos chunkPos, int seaLevel, NovigenDynamicRoots.Kinds roots) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        NovigenSections wood = new NovigenSections(level, NovigenLeafSweep::isWood);
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                int top = Math.min(maxY - 1, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) + 2);
                int bottom = Math.max(minY + 1, top - 70);
                for (int y = top; y >= bottom; y--) {
                    if (!wood.mayHold(x, y, z)) {
                        y &= ~15; // no trunk or branch in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    if (!NovigenLeafSweep.isWood(level.getBlockState(pos))) continue;
                    below.set(x, y - 1, z);
                    BlockState under = level.getBlockState(below);
                    if (roots.isRooty(under) && floatsOverAir(level, x, y - 1, z, minY)) {
                        // a tree on a root block with nothing under it (terrain carved away, a cave roof, an edge cut by a neighbour): it floats
                        removeTree(level, chunkPos, x, y, z, false);
                        level.setBlock(below, Blocks.AIR.defaultBlockState(), 2);
                        continue;
                    }
                    if (NovigenLeafSweep.isWood(under) || under.is(BlockTags.LEAVES) || under.isAir() || !under.getFluidState().isEmpty()) continue;
                    if (under.is(Blocks.SNOW)) { // snow layers on the ground: judge the block beneath them
                        below.set(x, y - 2, z);
                        under = level.getBlockState(below);
                    }
                    if (!badGround(level, chunkPos, x, y, z, under, below.immutable(), seaLevel, pos)) continue;
                    removeTree(level, chunkPos, x, y, z);
                }
            }
        }
    }

    /** True when the two blocks under the root block at (x, y, z) are air: nothing holds the soil up. */
    private static boolean floatsOverAir(WorldGenLevel level, int x, int y, int z, int minY) {
        if (y - 2 < minY) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y - 1, z);
        if (!level.getBlockState(p).isAir()) return false;
        p.setY(y - 2);
        return level.getBlockState(p).isAir();
    }

    private static boolean badGround(WorldGenLevel level, ChunkPos chunkPos, int x, int y, int z, BlockState under, BlockPos underPos, int seaLevel, BlockPos.MutableBlockPos pos) {
        boolean high = y > seaLevel + 40;
        // A Dynamic Trees root counts as soil only when it is not made of, or standing on, rock (rooty stone, a skin of dirt on a cliff face):
        // its namespace says nothing about what it imitates, and DT's own world generation grows trees on stone too.
        if (NovigenSiteRules.isRoot(under) && NovigenSiteRules.rootOnRock(level, under, underPos, seaLevel)) return true;
        if (NovigenTrees.isSnowCover(under)) {
            // snowy lowland biomes keep their trees on snow blocks; snow on a mountain top does not
            return high || !under.is(Blocks.SNOW_BLOCK);
        }
        if (!NovigenTrees.isSoilBelow(under)) return true;
        return NovigenTrees.snowTopNear(level, x, y, z, 3, seaLevel, pos);
    }

    /** Removes the trunk group at the base and its own crown, leaving leaves claimed by neighboring surviving trunks untouched. */
    private static void removeTree(WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz) {
        removeTree(level, chunkPos, bx, by, bz, true);
    }

    /** {@code needLeaves}: a trunk without any leaves is a log pillar (a village house) and stays; a tree that floats goes even without leaves. */
    private static void removeTree(WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz, boolean needLeaves) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        LongOpenHashSet trunkSet = new LongOpenHashSet();
        LongArrayList trunk = new LongArrayList();
        long start = BlockPos.asLong(bx, by, bz);
        trunkSet.add(start);
        trunk.add(start);
        boolean leafy = false;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        for (int head = 0; head < trunk.size() && trunk.size() < MAX_TRUNK; head++) {
            long cur = trunk.getLong(head);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                if (!inRegion(chunkPos, nx, nz) || ny < minY || ny >= maxY) continue;
                p.set(nx, ny, nz);
                BlockState s = level.getBlockState(p);
                if (s.is(BlockTags.LEAVES)) {
                    leafy = true;
                } else if (NovigenLeafSweep.isWood(s) && trunkSet.add(p.asLong())) {
                    trunk.add(p.asLong());
                }
            }
        }
        if (!leafy && needLeaves) {
            return;
        }

        LongArrayList otherTrunks = collectOtherTrunks(level, chunkPos, bx, by, bz, trunkSet, minY, maxY, p);
        LongArrayList leavesToRemove = collectOwnedLeaves(level, chunkPos, bx, by, bz, trunk, otherTrunks, minY, maxY, p);
        trunk.addAll(leavesToRemove);
        NovigenLeafSweep.removeTreeBlocks(level, trunk, p);
    }

    private static LongArrayList collectOtherTrunks(
            WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz,
            LongOpenHashSet trunkSet, int minY, int maxY, BlockPos.MutableBlockPos p
    ) {
        LongArrayList others = new LongArrayList();
        int yLo = Math.max(minY, by - 4);
        int yHi = Math.min(maxY - 1, by + 44);
        for (int x = bx - 13; x <= bx + 13; x++) {
            for (int z = bz - 13; z <= bz + 13; z++) {
                if (!inRegion(chunkPos, x, z)) continue;
                for (int y = yLo; y <= yHi; y++) {
                    p.set(x, y, z);
                    long key = p.asLong();
                    if (!trunkSet.contains(key) && NovigenLeafSweep.isWood(level.getBlockState(p))) {
                        others.add(key);
                    }
                }
            }
        }
        return others;
    }

    /**
     * Simultaneous level-by-level BFS from surviving neighboring trunks and the removed trunk so touching forest
     * canopies partition by trunk proximity (ties stay with surviving trunks).
     */
    private static LongArrayList collectOwnedLeaves(
            WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz,
            LongArrayList trunk, LongArrayList otherTrunks, int minY, int maxY, BlockPos.MutableBlockPos p
    ) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList keepFront = new LongArrayList();
        LongArrayList removeFront = new LongArrayList();
        LongArrayList leavesToRemove = new LongArrayList();

        seedAdjacentLeaves(level, chunkPos, bx, by, bz, 13, 3, 42, minY, maxY, otherTrunks, seen, keepFront, null, p);
        seedAdjacentLeaves(level, chunkPos, bx, by, bz, 9, 1, 40, minY, maxY, trunk, seen, removeFront, leavesToRemove, p);

        while ((!keepFront.isEmpty() || !removeFront.isEmpty()) && leavesToRemove.size() < MAX_LEAVES) {
            keepFront = stepLeafWave(level, chunkPos, bx, by, bz, 13, 3, 42, minY, maxY, keepFront, seen, null, MAX_LEAVES, p);
            removeFront = stepLeafWave(level, chunkPos, bx, by, bz, 9, 1, 40, minY, maxY, removeFront, seen, leavesToRemove, MAX_LEAVES, p);
        }
        return leavesToRemove;
    }

    private static void seedAdjacentLeaves(
            WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz, int maxHoriz, int down, int up,
            int minY, int maxY, LongArrayList sources, LongOpenHashSet seen,
            LongArrayList front, LongArrayList collected, BlockPos.MutableBlockPos p
    ) {
        for (int i = 0; i < sources.size(); i++) {
            long cur = sources.getLong(i);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, nx, ny, nz, seen, front, collected, p);
            }
        }
    }

    private static LongArrayList stepLeafWave(
            WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz, int maxHoriz, int down, int up,
            int minY, int maxY, LongArrayList frontier, LongOpenHashSet seen,
            LongArrayList collected, int cap, BlockPos.MutableBlockPos p
    ) {
        LongArrayList next = new LongArrayList();
        for (int i = 0; i < frontier.size(); i++) {
            if (collected != null && collected.size() >= cap) break;
            long cur = frontier.getLong(i);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, cx + 1, cy, cz, seen, next, collected, p);
            tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, cx - 1, cy, cz, seen, next, collected, p);
            tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, cx, cy + 1, cz, seen, next, collected, p);
            tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, cx, cy - 1, cz, seen, next, collected, p);
            tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, cx, cy, cz + 1, seen, next, collected, p);
            tryVisitLeaf(level, chunkPos, bx, by, bz, maxHoriz, down, up, minY, maxY, cx, cy, cz - 1, seen, next, collected, p);
        }
        return next;
    }

    private static void tryVisitLeaf(
            WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz, int maxHoriz, int down, int up,
            int minY, int maxY, int nx, int ny, int nz, LongOpenHashSet seen,
            LongArrayList nextFront, LongArrayList collected, BlockPos.MutableBlockPos p
    ) {
        if (Math.abs(nx - bx) > maxHoriz || Math.abs(nz - bz) > maxHoriz || ny < by - down || ny > by + up) return;
        if (ny < minY || ny >= maxY || !inRegion(chunkPos, nx, nz)) return;
        p.set(nx, ny, nz);
        long key = p.asLong();
        if (!level.getBlockState(p).is(BlockTags.LEAVES) || !seen.add(key)) return;
        nextFront.add(key);
        if (collected != null && collected.size() < MAX_LEAVES) {
            collected.add(key);
        }
    }

    private static boolean inRegion(ChunkPos center, int x, int z) {
        return Math.abs((x >> 4) - center.x) <= 1 && Math.abs((z >> 4) - center.z) <= 1;
    }
}
