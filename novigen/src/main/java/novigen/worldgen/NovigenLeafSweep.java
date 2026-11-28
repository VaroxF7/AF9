package novigen.worldgen;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Last decoration pass: removes leaf blocks that hang in the air with no branch, trunk or ground to hold them.
 * <p>
 * Those orphans come from several places: a later feature (ruins, boulders, fallen logs, caves) clearing a trunk
 * but not its crown, Dynamic Trees growth that stopped or was clipped at a chunk edge, and trees whose trunk was
 * cut by a neighbouring chunk. Dynamic Trees only drops such leaves when they are ticked, which never happens for
 * far chunks, so they stay visible as green blocks floating over water and on top of other canopies.
 * <p>
 * A group (touching leaves of one kind plus the trunks and branches they touch) is kept only when it reaches solid
 * ground (hedges and bushes sit on it, trees stand on it). A crown on a trunk that no longer reaches the ground is
 * removed with it. Leaves of a different kind do not hold a group, so a spruce top lying on a cherry canopy is removed. Groups that reach the edge of the world-gen region
 * are kept, because their support may lie in a chunk that cannot be read yet.
 */
final class NovigenLeafSweep {

    private static final int MARGIN = 8;
    private static final int MAX_GROUP = 700;
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private NovigenLeafSweep() {}

    static void sweep(WorldGenLevel level, ChunkPos chunkPos) {
        int minX = chunkPos.getMinBlockX() - MARGIN;
        int maxX = chunkPos.getMaxBlockX() + MARGIN;
        int minZ = chunkPos.getMinBlockZ() - MARGIN;
        int maxZ = chunkPos.getMaxBlockZ() + MARGIN;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        LongOpenHashSet seen = new LongOpenHashSet();
        NovigenSections leaves = new NovigenSections(level, state -> state.is(BlockTags.LEAVES));

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int floor = Math.max(minY, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
                int top = Math.min(maxY, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) + 1);
                for (int y = floor; y < top; y++) {
                    if (!leaves.mayHold(x, y, z)) {
                        y |= 15; // no leaves in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    if (!s.is(BlockTags.LEAVES) || seen.contains(pos.asLong())) continue;
                    LongArrayList group = new LongArrayList();
                    if (!isSupported(level, chunkPos, pos, s.getBlock(), seen, group, nb, minY, maxY)) {
                        removeTreeBlocks(level, group, nb);
                    }
                }
            }
        }
        dropUnsupportedVines(level, chunkPos);
    }

    /**
     * Flood fills the group around {@code start}: leaves of the same kind plus every trunk or branch block they touch (and
     * the trunk and branch blocks touching those). True when the group touches the ground (solid non-leaf, non-wood block,
     * which includes Dynamic Trees rooty soil) or the edge of the readable region. A crown still attached to a trunk
     * that itself hangs in the air is therefore removed together with it.
     */
    private static boolean isSupported(
            WorldGenLevel level, ChunkPos center, BlockPos start, Block leafBlock,
            LongOpenHashSet seen, LongArrayList group, BlockPos.MutableBlockPos nb, int minY, int maxY
    ) {
        boolean supported = false;
        LongArrayList queue = new LongArrayList();
        long first = start.asLong();
        seen.add(first);
        queue.add(first);
        group.add(first);
        for (int head = 0; head < queue.size(); head++) {
            long cur = queue.getLong(head);
            int cx = BlockPos.getX(cur);
            int cy = BlockPos.getY(cur);
            int cz = BlockPos.getZ(cur);
            for (int[] d : DIRS) {
                int nx = cx + d[0];
                int ny = cy + d[1];
                int nz = cz + d[2];
                if (ny < minY || ny >= maxY) continue;
                if (!inRegion(center, nx, nz)) {
                    supported = true; // support may be in a chunk we cannot read yet
                    continue;
                }
                nb.set(nx, ny, nz);
                BlockState s = level.getBlockState(nb);
                boolean take;
                if (s.is(BlockTags.LEAVES)) {
                    take = s.getBlock() == leafBlock;
                } else if (isWood(s)) {
                    take = true;
                } else {
                    if (isGround(level, nb, s)) supported = true;
                    take = false;
                }
                if (take) {
                    long l = nb.asLong();
                    if (seen.add(l)) {
                        queue.add(l);
                        group.add(l);
                    }
                }
            }
            if (group.size() > MAX_GROUP) {
                return true; // a canopy this big is a real tree
            }
        }
        return supported;
    }

    /** Logs and Dynamic Trees branches (including thick-trunk shells). */
    static boolean isWood(BlockState s) {
        return s.is(BlockTags.LOGS) || BRANCH_CLASS.get(s.getBlock().getClass());
    }

    /** Whether a block class is a Dynamic Trees branch or trunk shell, told by its name once per class and not once per block read. */
    private static final ClassValue<Boolean> BRANCH_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            String name = type.getName();
            return name.contains("BranchBlock") || name.contains("TrunkShell");
        }
    };

    /** Solid block that can hold a tree up: terrain, rocks, rooty soil. Not air, fluids, plants, leaves or wood. */
    private static boolean isGround(WorldGenLevel level, BlockPos pos, BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced()) return false;
        return s.blocksMotion() || !s.getCollisionShape(level, pos).isEmpty();
    }

    /**
     * Removes wood and leaf blocks at {@code positions}, clears snow above them, and removes any adjacent bee nests
     * left without an adjoining wood or leaf block.
     */
    static void removeTreeBlocks(WorldGenLevel level, LongArrayList positions, BlockPos.MutableBlockPos pos) {
        for (int i = 0; i < positions.size(); i++) {
            pos.set(positions.getLong(i));
            BlockState s = level.getBlockState(pos);
            if (!s.is(BlockTags.LEAVES) && !isWood(s)) continue;
            level.setBlock(pos, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock(), 2);
            NovigenSnowCleanup.clearAbove(level, pos);//the snow the freeze pass put on this crown
        }
        clearOrphanedBeeNests(level, positions, pos);
    }

    private static void clearOrphanedBeeNests(WorldGenLevel level, LongArrayList removedPositions, BlockPos.MutableBlockPos pos) {
        BlockPos.MutableBlockPos adj = new BlockPos.MutableBlockPos();
        LongOpenHashSet checked = new LongOpenHashSet();
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        for (int i = 0; i < removedPositions.size(); i++) {
            long cur = removedPositions.getLong(i);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            for (int[] d : DIRS) {
                int nx = cx + d[0], ny = cy + d[1], nz = cz + d[2];
                if (ny < minY || ny >= maxY) continue;
                long key = BlockPos.asLong(nx, ny, nz);
                if (!checked.add(key)) continue;
                pos.set(nx, ny, nz);
                if (!level.getBlockState(pos).is(Blocks.BEE_NEST)) continue;
                if (!hasAdjacentTreeSupport(level, nx, ny, nz, minY, maxY, adj)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    NovigenSnowCleanup.clearAbove(level, pos);
                }
            }
        }
    }

    private static boolean hasAdjacentTreeSupport(
            WorldGenLevel level, int x, int y, int z, int minY, int maxY, BlockPos.MutableBlockPos adj
    ) {
        for (int[] d : DIRS) {
            int ny = y + d[1];
            if (ny < minY || ny >= maxY) continue;
            adj.set(x + d[0], ny, z + d[2]);
            BlockState s = level.getBlockState(adj);
            if (isWood(s) || s.is(BlockTags.LEAVES)) return true;
        }
        return false;
    }

    /**
     * Scans top-down for hanging vines left floating after foliage or tree removal, pruning unsupported faces
     * and removing blocks that no longer attach to leaves, wood, solid terrain, or a surviving vine above.
     */
    static void dropUnsupportedVines(WorldGenLevel level, ChunkPos chunkPos) {
        int minX = chunkPos.getMinBlockX() - MARGIN;
        int maxX = chunkPos.getMaxBlockX() + MARGIN;
        int minZ = chunkPos.getMinBlockZ() - MARGIN;
        int maxZ = chunkPos.getMaxBlockZ() + MARGIN;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        NovigenSections vines = new NovigenSections(level, state -> state.getBlock() instanceof VineBlock);

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int top = Math.min(maxY - 1, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z));
                int bottom = Math.max(minY, top - 64);
                for (int y = top; y >= bottom; y--) {
                    if (!vines.mayHold(x, y, z)) {
                        y &= ~15; // no vines in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    if (!(s.getBlock() instanceof VineBlock)) continue;
                    BlockState cleaned = pruneUnsupportedVineFaces(level, pos, s, nb, maxY);
                    if (cleaned == null) {
                        level.setBlock(pos, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock(), 2);
                    } else if (cleaned != s) {
                        level.setBlock(pos, cleaned, 2);
                    }
                }
            }
        }
    }

    private static BlockState pruneUnsupportedVineFaces(
            WorldGenLevel level, BlockPos pos, BlockState state, BlockPos.MutableBlockPos nb, int maxY
    ) {
        BlockState above = Blocks.AIR.defaultBlockState();
        if (pos.getY() + 1 < maxY) {
            nb.set(pos.getX(), pos.getY() + 1, pos.getZ());
            above = level.getBlockState(nb);
        }

        boolean upSupported = state.getValue(VineBlock.UP) && isVineSupport(level, nb, above);
        boolean anySupported = upSupported;
        BlockState out = state;
        if (state.getValue(VineBlock.UP) && !upSupported) {
            out = out.setValue(VineBlock.UP, false);
        }

        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BooleanProperty prop = VineBlock.getPropertyForFace(dir);
            if (!state.getValue(prop)) continue;
            nb.set(pos.getX() + dir.getStepX(), pos.getY(), pos.getZ() + dir.getStepZ());
            BlockState side = level.getBlockState(nb);
            boolean supported = isVineSupport(level, nb, side) || (above.getBlock() instanceof VineBlock && above.getValue(prop));
            if (supported) {
                anySupported = true;
            } else {
                out = out.setValue(prop, false);
            }
        }
        return anySupported ? out : null;
    }

    private static boolean isVineSupport(WorldGenLevel level, BlockPos pos, BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty() || s.getBlock() instanceof VineBlock || s.is(Blocks.SNOW)) {
            return false;
        }
        return s.is(BlockTags.LEAVES) || isWood(s) || (!s.canBeReplaced() && (s.blocksMotion() || !s.getCollisionShape(level, pos).isEmpty()));
    }

    private static boolean inRegion(ChunkPos center, int x, int z) {
        return Math.abs((x >> 4) - center.x) <= 1 && Math.abs((z >> 4) - center.z) <= 1;
    }
}
