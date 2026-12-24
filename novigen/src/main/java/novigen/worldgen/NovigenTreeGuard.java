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
 * biome features, fallen logs): a tree must stand on soil. Each tree (its trunk, branches, roots and root block) is judged as a whole:
 * <ul>
 * <li>a tree that nothing holds (its ground carved away, a trunk cut off above, a root block over air or water) is removed;</li>
 * <li>a Dynamic Trees tree without a single leaf (a bare stem) is removed;</li>
 * <li>a tree whose every contact with the ground is bare stone, ore, gravel, snow or ice high on a mountain, or any other non-soil block,
 * is removed together with its crown. One good contact keeps it: a branch resting on a rock says nothing about the trunk.</li>
 * </ul>
 * Trees reaching the edge of the readable region are kept. Log pillars without leaves (village houses) are never touched. Runs just
 * before the leaf sweep.
 */
final class NovigenTreeGuard {

    private static final int MARGIN = 16;
    /** wood and root blocks of one tree (or of touching trees); anything bigger is left alone */
    private static final int MAX_TREE = 3000;
    private static final int MAX_LEAVES = 1600;
    /** how far under the sea level trees are looked for: deeper wood belongs to caves and structures */
    private static final int DEPTH_BELOW_SEA = 20;
    /** the block below first, the block above last */
    private static final int[][] FACES = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};

    private NovigenTreeGuard() {}

    static void sweep(WorldGenLevel level, ChunkPos chunkPos, int seaLevel) {
        sweep(level, chunkPos, seaLevel, NovigenDynamicRoots.dynamicTrees());
    }

    static void sweep(WorldGenLevel level, ChunkPos chunkPos, int seaLevel, NovigenDynamicRoots.Kinds roots) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        int bottom = Math.max(minY + 1, seaLevel - DEPTH_BELOW_SEA);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        NovigenSections wood = new NovigenSections(level, NovigenLeafSweep::isWood);
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int x = chunkPos.getMinBlockX() - MARGIN; x <= chunkPos.getMaxBlockX() + MARGIN; x++) {
            for (int z = chunkPos.getMinBlockZ() - MARGIN; z <= chunkPos.getMaxBlockZ() + MARGIN; z++) {
                // the whole column: the generation heightmaps are not updated by the features, so they know nothing about the trees
                for (int y = wood.down(x, maxY - 1, z); y >= bottom; y = wood.down(x, y - 1, z)) {
                    pos.set(x, y, z);
                    if (seen.contains(pos.asLong()) || !NovigenLeafSweep.isWood(wood.get(pos))) continue;
                    judge(level, chunkPos, pos.asLong(), seaLevel, roots, seen);
                }
            }
        }
    }

    /** Collects the tree that holds the wood block at {@code start} and removes it when it floats or stands on bad ground. */
    private static void judge(
            WorldGenLevel level, ChunkPos chunkPos, long start, int seaLevel, NovigenDynamicRoots.Kinds roots, LongOpenHashSet seen
    ) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        LongArrayList members = new LongArrayList();
        LongOpenHashSet own = new LongOpenHashSet();
        members.add(start);
        own.add(start);
        boolean leafy = false;
        boolean rooted = false;
        boolean branches = false;
        boolean unknown = false; // part of the tree lies outside what can be read
        boolean held = false;
        boolean goodGround = false;
        boolean badGround = false;

        for (int head = 0; head < members.size(); head++) {
            if (members.size() > MAX_TREE) {
                unknown = true;
                break;
            }
            long cur = members.getLong(head);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            p.set(cx, cy, cz);
            BlockState state = level.getBlockState(p);
            boolean rooty = roots.isRooty(state);
            boolean branch = !rooty && roots.isBranch(state);
            rooted |= rooty;
            branches |= branch;

            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                if (ny < minY || ny >= maxY) continue;
                if (!inRegion(chunkPos, nx, nz)) {
                    unknown = true;
                    continue;
                }
                n.set(nx, ny, nz);
                BlockState s = level.getBlockState(n);
                boolean face = Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1;
                boolean joins;
                if (roots.isRooty(s)) {
                    joins = face && !rooty; // a root block only joins what touches one of its faces
                } else {
                    joins = NovigenLeafSweep.isWood(s) && (face || !rooty); // wood joins diagonally too
                }
                if (s.is(BlockTags.LEAVES)) {
                    leafy = true;
                } else if (joins && own.add(n.asLong())) {
                    members.add(n.asLong());
                }
            }

            if (rooty) {
                // the root block is where the tree meets the ground; it may be held from below or by the ground around it
                for (int i = 0; i < 5; i++) {
                    n.set(cx + FACES[i][0], cy + FACES[i][1], cz + FACES[i][2]);
                    if (n.getY() < minY || !inRegion(chunkPos, n.getX(), n.getZ())) continue;
                    if (!holds(level, n, level.getBlockState(n), roots)) continue;
                    held = true;
                    if (badGround(level, chunkPos, cx, cy + 1, cz, state, p.immutable(), seaLevel, scratch)) badGround = true;
                    else goodGround = true;
                    break;
                }
                continue;
            }

            if (cy - 1 >= minY) {
                n.set(cx, cy - 1, cz);
                BlockState under = level.getBlockState(n);
                if (under.is(Blocks.SNOW)) { // snow layers on the ground: judge the block beneath them
                    n.set(cx, cy - 2, cz);
                    under = level.getBlockState(n);
                }
                if (holds(level, n, under, roots)) {
                    held = true;
                    if (badGround(level, chunkPos, cx, cy, cz, under, n.immutable(), seaLevel, scratch)) badGround = true;
                    else goodGround = true;
                }
            }
            // logs that are built into something (a beam in a wall) and roots that grip the ground are held from any side
            if (!held && (!branch || NovigenLeafSweep.isRoots(state))) {
                for (int[] f : FACES) {
                    n.set(cx + f[0], cy + f[1], cz + f[2]);
                    if (n.getY() < minY || n.getY() >= maxY || !inRegion(chunkPos, n.getX(), n.getZ())) continue;
                    if (holds(level, n, level.getBlockState(n), roots)) {
                        held = true;
                        break;
                    }
                }
            }
        }

        seen.addAll(own);
        if (unknown) return;
        boolean floating = !held && (leafy || rooted || branches);
        boolean onBadGround = badGround && !goodGround && leafy;
        // A Dynamic Trees tree that stands but has no leaf anywhere on it: its crown was removed later (a neighbouring chunk's Dynamic Trees
        // decoration clears leaves without telling us) or its growth failed halfway. That is a bare stem, never a wanted look. Only real Dynamic
        // Trees branches count (plain logs without leaves are village pillars and the like) and only trees that need no leaves.
        boolean bareStem = held && branches && !leafy && !floating && !onBadGround && !leaflessSpecies(level, members);
        if (bareStem) {
            removeTree(level, chunkPos, members, roots, false);
            return;
        }
        if (floating || onBadGround) {
            removeTree(level, chunkPos, members, roots, floating);
        }
    }

    /** Cacti and mushrooms of Dynamic Trees Plus are made of branches and never carry leaves. */
    private static boolean leaflessSpecies(WorldGenLevel level, LongArrayList members) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < members.size(); i++) {
            p.set(members.getLong(i));
            net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(level.getBlockState(p).getBlock());
            if (id == null) continue;
            String path = id.getPath();
            if (path.contains("cactus") || path.contains("mushroom") || path.contains("fungus") || path.contains("crimson") || path.contains("warped")
                    || path.contains("dead") || path.contains("bare")) return true;
        }
        return false;
    }

    /** A block a tree can rest on: solid, and neither part of a tree nor hanging from one. */
    private static boolean holds(WorldGenLevel level, BlockPos pos, BlockState s, NovigenDynamicRoots.Kinds roots) {
        return !s.is(BlockTags.LEAVES) && !NovigenLeafSweep.isWood(s) && !roots.isRooty(s) && NovigenLeafSweep.isGround(level, pos, s);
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

    /** Removes a tree and its own crown, leaving leaves claimed by neighboring surviving trunks untouched. */
    private static void removeTree(
            WorldGenLevel level, ChunkPos chunkPos, LongArrayList members, NovigenDynamicRoots.Kinds roots, boolean floating
    ) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        LongArrayList trunk = new LongArrayList();
        LongArrayList soil = new LongArrayList();
        LongOpenHashSet own = new LongOpenHashSet();
        long base = members.getLong(0);
        for (int i = 0; i < members.size(); i++) {
            long m = members.getLong(i);
            p.set(m);
            if (roots.isRooty(level.getBlockState(p))) {
                soil.add(m);
                continue;
            }
            trunk.add(m);
            own.add(m);
            if (BlockPos.getY(m) < BlockPos.getY(base)) base = m;
        }
        int bx = BlockPos.getX(base), by = BlockPos.getY(base), bz = BlockPos.getZ(base);
        LongArrayList otherTrunks = collectOtherTrunks(level, chunkPos, bx, by, bz, own, minY, maxY, p);
        LongArrayList leavesToRemove = collectOwnedLeaves(level, chunkPos, bx, by, bz, trunk, otherTrunks, minY, maxY, p);
        trunk.addAll(leavesToRemove);
        NovigenLeafSweep.removeTreeBlocks(level, trunk, p);
        if (floating) {
            // nothing held the root block either; a root block on bad ground is turned back into soil by the root sweep
            for (int i = 0; i < soil.size(); i++) {
                p.set(soil.getLong(i));
                BlockState s = level.getBlockState(p);
                level.setBlock(p, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock(), 2);
            }
        }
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
