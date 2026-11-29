package novigen.worldgen;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Last pass that deals with Dynamic Trees roots: a tree can be removed (bad ground, a crown without support, a cave or a fallen log cutting
 * the trunk) or can fail halfway while it grows, and every one of those paths removes wood and leaves but never the root block. What stays is
 * the root soil, a dirt-like block with the roots texture and no tree on it, and the surface roots lying around it.
 * <p>
 * A root block is only kept when a trunk or branch stands directly on it. A group of surface roots is only kept when it touches a trunk or
 * a root block, or reaches the edge of the region we can read. Everything else is put back to what it was before the tree: the soil of the
 * root block (through the mod's own {@code getDecayBlockState}, so water roots turn back into water), and air for loose surface roots.
 */
final class NovigenDynamicRoots {

    /** Which blocks are Dynamic Trees roots, and what a root block turns back into. The real one reads the mod's classes, tests use their own. */
    interface Kinds {
        /** the root block a tree grows from (soil that holds a trunk) */
        boolean isRooty(BlockState state);

        /** a root that lies on the ground around a trunk */
        boolean isSurfaceRoot(BlockState state);

        /** the block a root block turns back into when its tree is gone */
        BlockState decay(BlockGetter level, BlockPos pos, BlockState rooty);
    }

    private static final int MARGIN = 8;
    private static final int MAX_SURFACE_GROUP = 200;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private NovigenDynamicRoots() {}

    /** The Dynamic Trees classes, for the passes that need to know a root block when they see one. */
    static Kinds dynamicTrees() {
        return DYNAMIC_TREES;
    }

    static void sweep(WorldGenLevel level, ChunkPos chunkPos) {
        if (!NovigenDynamicTrees.isAvailable()) return;
        sweep(level, chunkPos, DYNAMIC_TREES);
    }

    static void sweep(WorldGenLevel level, ChunkPos chunkPos, Kinds kinds) {
        int minX = chunkPos.getMinBlockX() - MARGIN;
        int maxX = chunkPos.getMaxBlockX() + MARGIN;
        int minZ = chunkPos.getMinBlockZ() - MARGIN;
        int maxZ = chunkPos.getMaxBlockZ() + MARGIN;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        NovigenSections roots = new NovigenSections(level, s -> kinds.isRooty(s) || kinds.isSurfaceRoot(s));
        LongArrayList surface = new LongArrayList();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                // a root block counts as ground, so the root itself is just under the ocean floor height; the heightmaps may lag a little
                // behind what the features wrote, so look a few blocks above them as well
                int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), floor + 8);
                int from = Math.max(minY, floor - 4);
                int to = Math.min(maxY - 1, top);
                for (int y = from; y < to; y++) {
                    if (!roots.mayHold(x, y, z)) {
                        y |= 15; // nothing of the kind in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState s = level.getBlockState(pos);
                    if (kinds.isRooty(s)) {
                        nb.set(x, y + 1, z);
                        if (NovigenLeafSweep.isWood(level.getBlockState(nb))) continue; // a trunk stands on it
                        BlockState back = kinds.decay(level, pos.immutable(), s);
                        if (back == null || kinds.isRooty(back)) back = Blocks.DIRT.defaultBlockState();
                        level.setBlock(pos, back, 2);
                    } else if (kinds.isSurfaceRoot(s)) {
                        surface.add(pos.asLong());
                    }
                }
            }
        }
        dropLooseSurfaceRoots(level, chunkPos, kinds, surface, pos, nb);
    }

    /** Groups the surface roots that touch each other (side by side, one block up or down) and removes the groups that hold on to nothing. */
    private static void dropLooseSurfaceRoots(
            WorldGenLevel level, ChunkPos center, Kinds kinds, LongArrayList starts,
            BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos nb
    ) {
        if (starts.isEmpty()) return;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int i = 0; i < starts.size(); i++) {
            long start = starts.getLong(i);
            if (!seen.add(start)) continue;
            LongArrayList group = new LongArrayList();
            group.add(start);
            boolean held = false;
            // collect the whole group before deciding: stopping at the first hold would leave the roots further out to start groups of their own
            for (int head = 0; head < group.size() && group.size() <= MAX_SURFACE_GROUP; head++) {
                long cur = group.getLong(head);
                int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                            if (ny < minY || ny >= maxY || (dx == 0 && dy == 0 && dz == 0)) continue;
                            if (!inRegion(center, nx, nz)) {
                                held = true; // the trunk may stand in a chunk we cannot read yet
                                continue;
                            }
                            nb.set(nx, ny, nz);
                            BlockState s = level.getBlockState(nb);
                            if (NovigenLeafSweep.isWood(s) || kinds.isRooty(s)) {
                                held = true;
                                continue;
                            }
                            // only roots side by side (a corner or a block above or below does not join two roots)
                            if ((dx == 0) != (dz == 0) && kinds.isSurfaceRoot(s) && seen.add(nb.asLong())) {
                                group.add(nb.asLong());
                            }
                        }
                    }
                }
            }
            if (group.size() > MAX_SURFACE_GROUP) held = true; // far too many roots to be a stray piece
            if (held) continue;
            for (int g = 0; g < group.size(); g++) {
                pos.set(group.getLong(g));
                BlockState s = level.getBlockState(pos);
                if (!kinds.isSurfaceRoot(s)) continue;
                level.setBlock(pos, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock(), 2);
            }
        }
    }

    private static boolean inRegion(ChunkPos center, int x, int z) {
        return Math.abs((x >> 4) - center.x) <= 1 && Math.abs((z >> 4) - center.z) <= 1;
    }

    // ---- the Dynamic Trees classes, read through reflection so the mod stays optional --------------------------------------------------

    private static final String ROOTY_CLASS = "com.ferreusveritas.dynamictrees.block.rooty.RootyBlock";
    private static final String SURFACE_ROOT_CLASS = "com.ferreusveritas.dynamictrees.block.branch.SurfaceRootBlock";

    private static final ClassValue<Boolean> ROOTY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return extendsNamed(type, ROOTY_CLASS);
        }
    };

    private static final ClassValue<Boolean> SURFACE_ROOT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return extendsNamed(type, SURFACE_ROOT_CLASS);
        }
    };

    private static final ConcurrentHashMap<Class<?>, Method> DECAY = new ConcurrentHashMap<>();
    /** marks a root class without the decay method (a map cannot hold null) */
    private static final Method NO_METHOD = Object.class.getMethods()[0];

    private static boolean extendsNamed(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (c.getName().equals(name)) return true;
        }
        return false;
    }

    private static final Kinds DYNAMIC_TREES = new Kinds() {
        @Override
        public boolean isRooty(BlockState state) {
            return ROOTY.get(state.getBlock().getClass());
        }

        @Override
        public boolean isSurfaceRoot(BlockState state) {
            return SURFACE_ROOT.get(state.getBlock().getClass());
        }

        @Override
        public BlockState decay(BlockGetter level, BlockPos pos, BlockState rooty) {
            Block block = rooty.getBlock();
            try {
                Method m = DECAY.computeIfAbsent(block.getClass(), c -> {
                    try {
                        return c.getMethod("getDecayBlockState", BlockState.class, BlockGetter.class, BlockPos.class);
                    } catch (ReflectiveOperationException e) {
                        return NO_METHOD;
                    }
                });
                if (m != NO_METHOD && m.invoke(block, rooty, level, pos) instanceof BlockState decayed) return decayed;
            } catch (Throwable ignored) {
                // not the API assumed: use the soil the mod says the root is made of
            }
            BlockState primitive = NovigenSiteRules.primitiveSoil(rooty);
            return primitive != null ? primitive : Blocks.DIRT.defaultBlockState();
        }
    };
}
