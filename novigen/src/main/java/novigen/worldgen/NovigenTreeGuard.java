package novigen.worldgen;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Last line of defence for tree placement, whoever placed the tree (Novigen's own trees, Dynamic Trees, vanilla or Biomes O' Plenty
 * biome features, fallen logs): a tree must stand on soil. Any tree whose trunk base rests on bare stone, ore, gravel, snow or ice
 * high on a mountain, or any other non-soil block, is removed together with its crown. Log pillars without leaves (village
 * houses, ruins) are never touched. Runs just before the leaf sweep.
 */
final class NovigenTreeGuard {

    private static final int MAX_TRUNK = 900;
    private static final int MAX_LEAVES = 1600;

    private NovigenTreeGuard() {}

    static void sweep(WorldGenLevel level, ChunkPos chunkPos, int seaLevel) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                int top = Math.min(maxY - 1, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) + 2);
                int bottom = Math.max(minY + 1, top - 70);
                for (int y = top; y >= bottom; y--) {
                    pos.set(x, y, z);
                    if (!isTrunk(level.getBlockState(pos))) continue;
                    below.set(x, y - 1, z);
                    BlockState under = level.getBlockState(below);
                    if (isTrunk(under) || under.is(BlockTags.LEAVES) || under.isAir() || !under.getFluidState().isEmpty()) continue;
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

    private static boolean isTrunk(BlockState s) {
        if (s.is(BlockTags.LOGS)) return true;
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        return key != null && key.getNamespace().startsWith("dynamictrees") && s.getBlock().getClass().getName().contains("Branch");
    }

    /** Removes the trunk group at the base and its crown; leaves the block untouched when no leaves hang on it (a log pillar, not a tree). */
    private static void removeTree(WorldGenLevel level, ChunkPos chunkPos, int bx, int by, int bz) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList trunk = new LongArrayList();
        long start = BlockPos.asLong(bx, by, bz);
        seen.add(start);
        trunk.add(start);
        boolean leafy = false;
        for (int head = 0; head < trunk.size() && trunk.size() < MAX_TRUNK; head++) {
            long cur = trunk.getLong(head);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                if (!inRegion(chunkPos, nx, nz) || ny < level.getMinBuildHeight() || ny >= level.getMaxBuildHeight()) continue;
                p.set(nx, ny, nz);
                BlockState s = level.getBlockState(p);
                if (s.is(BlockTags.LEAVES)) {
                    leafy = true;
                } else if (isTrunk(s) && seen.add(p.asLong())) {
                    trunk.add(p.asLong());
                }
            }
        }
        if (!leafy) return;

        BlockState air = Blocks.AIR.defaultBlockState();
        LongOpenHashSet leaves = new LongOpenHashSet();
        LongArrayList queue = new LongArrayList();
        for (int i = 0; i < trunk.size(); i++) {
            long cur = trunk.getLong(i);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                if (!inRegion(chunkPos, nx, nz)) continue;
                p.set(nx, ny, nz);
                if (level.getBlockState(p).is(BlockTags.LEAVES) && leaves.add(p.asLong())) queue.add(p.asLong());
            }
            p.set(cur);
            level.setBlock(p, air, 2);
            NovigenSnowCleanup.clearAbove(level, p);
        }
        for (int head = 0; head < queue.size() && queue.size() < MAX_LEAVES; head++) {
            long cur = queue.getLong(head);
            int cx = BlockPos.getX(cur), cy = BlockPos.getY(cur), cz = BlockPos.getZ(cur);
            if (Math.abs(cx - bx) > 9 || Math.abs(cz - bz) > 9 || cy < by - 1 || cy > by + 40) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1) continue;
                int nx = cx + dx, ny = cy + dy, nz = cz + dz;
                if (!inRegion(chunkPos, nx, nz)) continue;
                p.set(nx, ny, nz);
                if (level.getBlockState(p).is(BlockTags.LEAVES) && leaves.add(p.asLong())) queue.add(p.asLong());
            }
        }
        for (int i = 0; i < queue.size(); i++) {
            long cur = queue.getLong(i);
            if (Math.abs(BlockPos.getX(cur) - bx) > 9 || Math.abs(BlockPos.getZ(cur) - bz) > 9
                    || BlockPos.getY(cur) < by - 1 || BlockPos.getY(cur) > by + 40) continue;
            p.set(cur);
            if (level.getBlockState(p).is(BlockTags.LEAVES)) {
                level.setBlock(p, air, 2);
                NovigenSnowCleanup.clearAbove(level, p);//the snow the freeze pass put on this crown
            }
        }
    }

    private static boolean inRegion(ChunkPos center, int x, int z) {
        return Math.abs((x >> 4) - center.x) <= 1 && Math.abs((z >> 4) - center.z) <= 1;
    }
}
