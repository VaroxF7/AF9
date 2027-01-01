package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.TerraFormations;
import com.ashfall.terrain.block.CaveFormationBlock;

/**
 * Stalactites, stalagmites and giant spikes in every cave, placed with the rules of TerraFirmaCraft's cave spikes (EUPL-1.2, see
 * CREDITS-textures.md): every carved cave air block is a candidate. One in {@value #SMALL_RARITY} starts a small spike (2 to 4 blocks) on the ceiling
 * or floor next to it, the direction picked at random and flipped when the wall is no rock; one in {@value #LARGE_RARITY} (25 or more blocks above the
 * world bottom) starts a large spike, a rock cone 6 to 16 blocks high with small spikes around its flanks. The spike block is the formation of
 * the rock of the wall ({@link TerraFormations}), so a marble cave has marble spikes. Runs before {@link TerraCaveSlabsGen}, which smooths
 * floors and ceilings with slabs afterwards.
 */
public final class TerraCaveFormations {

    private TerraCaveFormations() {}

    static final int SMALL_RARITY = 8;
    static final int LARGE_RARITY = 167;
    private static final int LARGE_MIN_ABOVE_BOTTOM = 25;
    /** a spike never starts within this many blocks (sideways) of another formation, so a cave gets clusters with air between them, not a forest */
    static final int SPACING = 2;
    /** safety valve per chunk: spikes started (small, large) */
    static final int MAX_SMALL_PER_CHUNK = 48;
    static final int MAX_LARGE_PER_CHUNK = 2;

    /** Thickness of the piece {@code k} blocks from the tip of a formation {@code length} long (k = 0 is the tip). */
    static SpeleothemThickness thickness(int k, int length, boolean merged) {
        if (k == 0) return merged ? SpeleothemThickness.TIP_MERGE : SpeleothemThickness.TIP;
        if (k == 1) return SpeleothemThickness.FRUSTUM;
        return k == length - 1 ? SpeleothemThickness.BASE : SpeleothemThickness.MIDDLE;
    }

    /** Number of blocks of a small spike for a size roll (TFC: under 0.2 two, under 0.7 three, else the wall block plus three). */
    static int smallLength(float sizeWeight) {
        return sizeWeight < 0.2f ? 2 : 3;
    }

    private static boolean carved(BlockState s) {
        return s.is(Blocks.CAVE_AIR);
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, StructureManager structures, RandomSource rand) {
        int minY = level.getMinY() + 2;
        int bottom = level.getMinY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        TerraSections air = new TerraSections(level, TerraCaveFormations::carved);
        int[] started = new int[2];
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = chunkPos.getMinBlockX() + lx;
                int z = chunkPos.getMinBlockZ() + lz;
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                for (int y = top; y >= minY; y--) {
                    if (!air.mayHold(x, y, z)) {
                        y &= ~15; // nothing carved in this section
                        continue;
                    }
                    pos.set(x, y, z);
                    if (!carved(level.getBlockState(pos))) continue;
                    if (started[0] < MAX_SMALL_PER_CHUNK && rand.nextInt(SMALL_RARITY) == 0) {
                        if (start(level, pos, rand, structures, false)) started[0]++;
                    }
                    if (started[1] < MAX_LARGE_PER_CHUNK && y >= bottom + LARGE_MIN_ABOVE_BOTTOM && rand.nextInt(LARGE_RARITY) == 0) {
                        if (start(level, pos, rand, structures, true)) started[1]++;
                    }
                }
            }
        }
    }

    /** TFC's choice of direction: a random one, the opposite one when the wall behind is no rock. */
    private static boolean start(WorldGenLevel level, BlockPos origin, RandomSource rand, StructureManager structures, boolean large) {
        if (crowded(level, origin)) return false;
        if (structures != null && GameStructures.anyAt(structures, origin)) return false;
        BlockPos pos = origin.immutable();
        Direction dir = rand.nextBoolean() ? Direction.UP : Direction.DOWN;
        return tryPlace(level, pos, dir, rand, large) || tryPlace(level, pos, dir.getOpposite(), rand, large);
    }

    /** True when a formation block stands within {@link #SPACING} blocks sideways and one block up or down. */
    private static boolean crowded(WorldGenLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -SPACING; dx <= SPACING; dx++) {
            for (int dz = -SPACING; dz <= SPACING; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (level.getBlockState(p.setWithOffset(pos, dx, dy, dz)).getBlock() instanceof CaveFormationBlock) return true;
                }
            }
        }
        return false;
    }

    private static boolean tryPlace(WorldGenLevel level, BlockPos pos, Direction dir, RandomSource rand, boolean large) {
        BlockState wall = level.getBlockState(pos.relative(dir.getOpposite()));
        Block formation = TerraFormations.formationOf(wall.getBlock());
        if (formation == null) return false;
        BlockState raw = wall.getBlock().defaultBlockState();
        if (large) largeSpike(level, pos, formation, raw, dir, rand);
        else smallSpike(level, pos, formation, raw, dir, rand.nextFloat());
        return true;
    }

    private static void smallSpike(WorldGenLevel level, BlockPos pos, Block formation, BlockState raw, Direction dir, float sizeWeight) {
        int length = smallLength(sizeWeight);
        int start = 0;
        if (sizeWeight >= 0.7f) {
            replaceWithoutFluid(level, pos, raw); // the cell next to the wall becomes rock, the spike grows from it
            start = 1;
        }
        for (int j = 0; j < length; j++) {
            BlockPos p = pos.relative(dir, start + j);
            if (!replace(level, p, formation, dir, thickness(length - 1 - j, length, false))) break;
        }
    }

    /** A rock cone with small spikes on its flanks, as in TFC's large cave spikes. */
    private static void largeSpike(WorldGenLevel level, BlockPos pos, Block formation, BlockState raw, Direction dir, RandomSource random) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int height = 6 + random.nextInt(11);
        int radius = 2 + random.nextInt(1);
        int maxHeightReached = 0;
        for (int y = -3; y <= height; y++) {
            float radiusSquared = radius * (1 - 1.5f * Math.abs(y) / height);
            if (radiusSquared < 0) continue;
            radiusSquared *= radiusSquared;
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    p.set(pos).move(x, y * dir.getStepY(), z);
                    float actual = ((x * x) + (z * z)) / radiusSquared;
                    if (actual < 0.7f) {
                        replaceWithoutFluid(level, p, raw);
                        if (x == 0 && z == 0) maxHeightReached = y;
                    } else if (actual < 0.85f && random.nextBoolean()) {
                        if (level.getBlockState(p.offset(0, -dir.getStepY(), 0)) == raw) replaceWithoutFluid(level, p, raw);
                    } else if (actual < 1.0f && random.nextInt(3) == 0 && y > 0) {
                        smallSpike(level, p.immutable(), formation, raw, dir, random.nextFloat());
                    }
                }
            }
        }
        smallSpike(level, pos.relative(dir, maxHeightReached - 1), formation, raw, dir, 1.0f);
    }

    /** Puts a formation piece into a carved air block (or a water block, waterlogged); returns false when the cell is taken. */
    private static boolean replace(WorldGenLevel level, BlockPos pos, Block formation, Direction tip, SpeleothemThickness thickness) {
        BlockState now = level.getBlockState(pos);
        boolean water = false; // no spikes standing in water (the river caves stay open)
        if (!carved(now)) return false;
        level.setBlock(pos, formation.defaultBlockState()
                .setValue(CaveFormationBlock.TIP_DIRECTION, tip)
                .setValue(CaveFormationBlock.THICKNESS, thickness)
                .setValue(CaveFormationBlock.WATERLOGGED, water), 2);
        return true;
    }

    private static void replaceWithoutFluid(WorldGenLevel level, BlockPos pos, BlockState state) {
        BlockState now = level.getBlockState(pos);
        if (carved(now) || now.is(Blocks.WATER) || now.is(Blocks.LAVA)) level.setBlock(pos, state, 2);
    }
}
