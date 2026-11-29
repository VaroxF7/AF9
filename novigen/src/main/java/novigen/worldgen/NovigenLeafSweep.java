package novigen.worldgen;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Last decoration pass: removes leaf blocks that hang in the air with no branch, trunk or ground to hold them.
 * <p>
 * Those orphans come from several places: a later feature (fallen logs, caves) clearing a trunk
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

    /** a later chunk can cut or remove a tree up to a whole chunk away, so the neighbours are looked at in full */
    private static final int MARGIN = 16;
    private static final int MAX_GROUP = 700;
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static final int[][] AROUND = around();

    private NovigenLeafSweep() {}

    private static int[][] around() {
        int[][] out = new int[26][];
        int i = 0;
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            if (x != 0 || y != 0 || z != 0) out[i++] = new int[]{x, y, z};
        }
        return out;
    }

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
        LongOpenHashSet held = new LongOpenHashSet();
        NovigenSections leaves = new NovigenSections(level, state -> state.is(BlockTags.LEAVES));

        // the whole height of the column, not up to the world surface heightmap: the generation heightmaps of a neighbour chunk that was
        // decorated before this one do not know about the blocks written now, so a crown taller than the old surface would not be looked at.
        // Sections without leaves are skipped from their palette, so this costs no more than the height range did.
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y < maxY; y++) {
                    if (!leaves.mayHold(x, y, z)) {
                        y |= 15; // no leaves in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    if (!s.is(BlockTags.LEAVES) || seen.contains(pos.asLong())) continue;
                    LongArrayList group = new LongArrayList();
                    if (isSupported(level, chunkPos, pos, s.getBlock(), seen, held, group, nb, minY, maxY)) {
                        held.addAll(group);
                    } else {
                        removeTreeBlocks(level, group, nb);
                    }
                }
            }
        }
        dropUnsupportedVines(level, chunkPos);
        dropUnsupportedFoliage(level, chunkPos);
    }

    /**
     * Flood fills the group around {@code start}: leaves of the same kind plus every trunk or branch block they touch (and
     * the trunk and branch blocks touching those). True when the group touches the ground (solid non-leaf, non-wood block,
     * which includes Dynamic Trees rooty soil) or the edge of the readable region. A crown still attached to a trunk
     * that itself hangs in the air is therefore removed together with it. Dynamic Trees leaves only live on a branch, so for them the
     * ground alone is not enough: a blob of them that rests on the ground with no branch in it (what stays when a tree is cut away or
     * its growth fails) is removed.
     */
    private static boolean isSupported(
            WorldGenLevel level, ChunkPos center, BlockPos start, Block leafBlock,
            LongOpenHashSet seen, LongOpenHashSet held, LongArrayList group, BlockPos.MutableBlockPos nb, int minY, int maxY
    ) {
        boolean grounded = false;
        boolean edge = false;
        boolean wood = false;
        boolean needsWood = DYNAMIC_LEAVES.get(leafBlock.getClass());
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
            nb.set(cx, cy, cz);
            // trunks that step diagonally (acacia, leaning trunks) are one trunk, so wood also looks across edges and corners
            int[][] steps = isWood(level.getBlockState(nb)) ? AROUND : DIRS;
            for (int[] d : steps) {
                int nx = cx + d[0];
                int ny = cy + d[1];
                int nz = cz + d[2];
                if (ny < minY || ny >= maxY) continue;
                boolean face = Math.abs(d[0]) + Math.abs(d[1]) + Math.abs(d[2]) == 1;
                if (!inRegion(center, nx, nz)) {
                    edge = true; // support may be in a chunk we cannot read yet
                    continue;
                }
                nb.set(nx, ny, nz);
                BlockState s = level.getBlockState(nb);
                boolean take;
                if (s.is(BlockTags.LEAVES)) {
                    take = face && s.getBlock() == leafBlock;
                } else if (isWood(s)) {
                    take = true;
                    wood = true;
                } else {
                    // a root block is where a tree stands, also under water; whether it floats is the tree guard's question
                    if (face && (NovigenDynamicRoots.dynamicTrees().isRooty(s) || isGround(level, nb, s))) grounded = true;
                    take = false;
                }
                if (take) {
                    long l = nb.asLong();
                    if (held.contains(l)) {
                        // part of a group that was kept (a second kind of leaves on the same trunk, the rest of a very big crown)
                        grounded = true;
                        wood = true;
                    } else if (seen.add(l)) {
                        queue.add(l);
                        group.add(l);
                    }
                }
            }
            if (group.size() > MAX_GROUP) {
                return true; // a canopy this big is a real tree
            }
        }
        return edge || (grounded && (wood || !needsWood));
    }

    /** A Dynamic Trees branch, trunk shell or aerial root, as opposed to a plain log. */
    static boolean isBranch(BlockState s) {
        return BRANCH_CLASS.get(s.getBlock().getClass());
    }

    /** A Dynamic Trees aerial root (mangroves stand on them). */
    static boolean isRoots(BlockState s) {
        return isBranch(s) && s.getBlock().getClass().getSimpleName().contains("Roots");
    }

    /** Logs and Dynamic Trees branches (including thick-trunk shells). */
    static boolean isWood(BlockState s) {
        return s.is(BlockTags.LOGS) || BRANCH_CLASS.get(s.getBlock().getClass());
    }

    /**
     * Whether a block class is a Dynamic Trees branch, trunk shell or aerial root (all of them extend the mod's BranchBlock), told by its
     * name once per class and not once per block read.
     */
    private static final ClassValue<Boolean> BRANCH_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                String name = c.getName();
                if (name.contains("BranchBlock") || name.contains("TrunkShell")) return true;
            }
            return false;
        }
    };

    /** Whether a leaves block class is the Dynamic Trees one, which only exists on a branch. */
    private static final ClassValue<Boolean> DYNAMIC_LEAVES = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                if (c.getName().equals("com.ferreusveritas.dynamictrees.block.leaves.DynamicLeavesBlock")) return true;
            }
            return false;
        }
    };

    /** Solid block that can hold a tree up: terrain, rocks, rooty soil. Not air, fluids, plants, leaves or wood. */
    static boolean isGround(WorldGenLevel level, BlockPos pos, BlockState s) {
        // water and lava hold nothing, but a solid block with water in it (mangrove roots) does
        if (s.isAir() || s.getBlock() instanceof LiquidBlock || s.canBeReplaced()) return false;
        // what hangs on a tree cannot hold it up
        if (s.is(Blocks.BEE_NEST) || foliageKind(s.getBlock()) != NOT_FOLIAGE) return false;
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
                // the whole column (empty sections are skipped): the surface heightmap of a neighbour chunk does not follow what is written now
                for (int y = maxY - 1; y >= minY; y--) {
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

    static final int NOT_FOLIAGE = 0;
    static final int HANGING = 1;
    static final int PILE = 2;
    private static final ConcurrentHashMap<Block, Integer> FOLIAGE = new ConcurrentHashMap<>();

    /**
     * Foliage that is not a leaves block or a vine and so is not seen by the crown sweep: the hanging willow and wisteria leaves (they
     * hang below the crown), Spanish moss, glowworm silk and the pinecones of the Environmental pines, and the leaf piles (they lie on a crown or on the ground).
     */
    private static int foliageKind(Block block) {
        Integer known = FOLIAGE.get(block);
        if (known != null) return known;
        int kind = NOT_FOLIAGE;
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
        if (key != null && !(block instanceof VineBlock)) {
            kind = foliageKindOfPath(key.getPath());
        }
        FOLIAGE.put(block, kind);
        return kind;
    }

    /**
     * The kind for a block registry path. Environmental's pinecones (and the waxed ones) are decorations that hang below a pine crown
     * from the block above, so they count as hanging foliage: without the crown they float in the air.
     */
    static int foliageKindOfPath(String path) {
        if (path.endsWith("leaf_pile")) return PILE;
        if ((path.contains("hanging") && path.contains("leaves")) || path.contains("spanish_moss") || path.contains("glowworm_silk")
                || path.equals("pinecone") || path.equals("waxed_pinecone")) {
            return HANGING;
        }
        return NOT_FOLIAGE;
    }

    /**
     * Removes hanging foliage with nothing to hang from and leaf piles with nothing under them. Runs after the crowns were swept, top
     * down, so a chain of hanging leaves goes with the crown it hung from. Willow leaves that hang below a crown are not in the leaves
     * tag, so the crown sweep did not know them: they stayed floating in the air when their tree was removed or its leaves decayed.
     */
    static void dropUnsupportedFoliage(WorldGenLevel level, ChunkPos chunkPos) {
        dropUnsupportedFoliage(level, chunkPos, NovigenLeafSweep::foliageKind);
    }

    /** {@code kindOf} tells {@link #HANGING}, {@link #PILE} or {@link #NOT_FOLIAGE} for a block (the sweep knows the names of the mods' blocks, tests use their own). */
    static void dropUnsupportedFoliage(WorldGenLevel level, ChunkPos chunkPos, ToIntFunction<Block> kindOf) {
        int minX = chunkPos.getMinBlockX() - MARGIN;
        int maxX = chunkPos.getMaxBlockX() + MARGIN;
        int minZ = chunkPos.getMinBlockZ() - MARGIN;
        int maxZ = chunkPos.getMaxBlockZ() + MARGIN;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        NovigenSections foliage = new NovigenSections(level, state -> kindOf.applyAsInt(state.getBlock()) != NOT_FOLIAGE);

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = maxY - 1; y >= minY; y--) {
                    if (!foliage.mayHold(x, y, z)) {
                        y &= ~15; // none in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    int kind = kindOf.applyAsInt(s.getBlock());
                    if (kind == NOT_FOLIAGE) continue;
                    boolean held;
                    if (kind == HANGING) {
                        BlockState above = Blocks.AIR.defaultBlockState();
                        if (y + 1 < maxY) {
                            nb.set(x, y + 1, z);
                            above = level.getBlockState(nb);
                        }
                        held = kindOf.applyAsInt(above.getBlock()) == HANGING || isVineSupport(level, nb, above);
                    } else {
                        BlockState below = Blocks.AIR.defaultBlockState();
                        if (y - 1 >= minY) {
                            nb.set(x, y - 1, z);
                            below = level.getBlockState(nb);
                        }
                        held = isVineSupport(level, nb, below) || s.canSurvive(level, pos);
                    }
                    if (!held) {
                        level.setBlock(pos, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock(), 2);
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
