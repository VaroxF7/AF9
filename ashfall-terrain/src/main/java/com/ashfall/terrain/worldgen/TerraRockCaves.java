package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraRockCaveBlocks;
import com.ashfall.terrain.TerraRockCaveBlocks.Rock;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The look of the ordinary caves, every cave that is in no cave biome, and of the vibrant caverns: natural rock is most of the picture, and what lies on it comes in big patches of
 * one material each. Floors of moss, gravel and rubble of the rock around them, flowstone on the walls of limestone, marble and the like, mossy cobble where it is
 * wet, bare rubble and calcite in the deep. How green a cave is follows the land above it: rain makes it so, deserts and deep rock are dry.
 *
 * <p>All of it is a function of the position and the seed. The faces are walked by {@link TerraCaveBiomes}, what grows on them is set by {@link TerraCaveLife}.
 */
final class TerraRockCaves {
    /** caves nearer to the ground than this (give or take a few blocks) keep their bare rock: the far terrain shows them through their mouths */
    private static final int BARE_UNDER_GROUND = 22;
    /** the heights between which the green fades out, from none to all of it */
    private static final float DRY_BELOW = -28f, GREEN_ABOVE = 12f;
    /** the deepslate of the caves reaches up to this height in places */
    private static final float DEEP_EDGE = 9f;
    /** noise above this is a place where the ordinary caves are green; most of them are bare rock (Janne 2026-12-24: "not all caves should be covered in moss") */
    private static final float GREEN_PLACE = 0.30f;
    /** {@link #life} above this is wet ground: moss, ferns, mushrooms */
    static final float WET = 0.45f;
    /** {@link #flowCover} above this is flowstone, in rock that makes it */
    static final float FLOW = 0.16f;

    /** the land is asked for every 8 blocks, from 16 blocks before the chunk to 16 behind it */
    private static final int STEP = 8, POINTS = 7;

    private final NoiseGenerator n;
    private final int x0, z0;
    private final float[] ground = new float[POINTS * POINTS], rain = new float[POINTS * POINTS];
    private int highest = Integer.MIN_VALUE;
    /** {@link #limit} per column, plus {@link #KNOWN}; 0 is not worked out yet */
    private final int[] limits = new int[WIDTH * WIDTH];
    private static final int WIDTH = 48, KNOWN = 1 << 16;

    TerraRockCaves(TerraBiomeSource biomes, int minX, int minZ) {
        this(biomes.getTerrainNoise(), minX, minZ, biomes::groundAt, (x, z) -> dampness(biomes.climateAt(x, z)));
    }

    /** What the land over a cave is like. */
    interface Land {
        float at(int x, int z);
    }

    TerraRockCaves(NoiseGenerator n, int minX, int minZ, Land ground, Land dampness) {
        this.n = n;
        this.x0 = minX - 16;
        this.z0 = minZ - 16;
        for (int i = 0; i < POINTS; i++) {
            for (int k = 0; k < POINTS; k++) {
                int x = this.x0 + i * STEP, z = this.z0 + k * STEP;
                this.ground[i * POINTS + k] = ground.at(x, z);
                this.rain[i * POINTS + k] = dampness.at(x, z);
                this.highest = Math.max(this.highest, (int) this.ground[i * POINTS + k]);
            }
        }
        this.highest += 6 - BARE_UNDER_GROUND;
    }

    /** 0..1 from the climate ({@link TerraBiomeSource#climateAt}): rain makes it damp, frost dries it. */
    private static float dampness(double[] climate) {
        return TerraIceSystem.smooth(-0.40f, 0.25f, (float) climate[1]) * (0.35f + 0.65f * TerraIceSystem.smooth(-0.50f, -0.10f, (float) climate[0]));
    }

    private float between(float[] values, int x, int z) {
        float fx = GameMath.clamp((x - this.x0) / (float) STEP, 0f, POINTS - 1.001f), fz = GameMath.clamp((z - this.z0) / (float) STEP, 0f, POINTS - 1.001f);
        int i = (int) fx, k = (int) fz;
        float tx = fx - i, tz = fz - k;
        return Mth.lerp(tx, Mth.lerp(tz, values[i * POINTS + k], values[i * POINTS + k + 1]), Mth.lerp(tz, values[(i + 1) * POINTS + k], values[(i + 1) * POINTS + k + 1]));
    }

    /** The highest block that any column of the chunk dresses. */
    int highest() {
        return this.highest;
    }

    /** The highest block a column dresses. */
    int limit(int x, int z) {
        int i = x - this.x0, k = z - this.z0;
        if (i < 0 || k < 0 || i >= WIDTH || k >= WIDTH) return computeLimit(x, z);
        int known = this.limits[i * WIDTH + k];
        if (known == 0) this.limits[i * WIDTH + k] = known = computeLimit(x, z) + KNOWN;
        return known - KNOWN;
    }

    private int computeLimit(int x, int z) {
        return Math.round(between(this.ground, x, z) - BARE_UNDER_GROUND + 5f * this.n.noise2(x / 11f + 301.5f, z / 11f - 77.2f));
    }

    /** How deep under the ground a place lies, roughly. */
    int depth(int x, int y, int z) {
        return Math.round(between(this.ground, x, z)) - y;
    }

    /** How green a place is, about -0.4 .. 1.2; over {@link #WET} moss grows. Every vibrant cavern is green, of the ordinary caves only those in a {@link #green} place. */
    float life(int x, int y, int z, boolean vibrant) {
        float damp = damp(x, y, z);
        damp = vibrant ? Math.max(damp, 0.70f) : damp <= 0f ? 0f : damp * green(this.n, x, y, z);
        return living(damp, x, y, z);
    }

    /** As {@link #life}, but in the caves without moss too: for the water and what lives on dripping stone. */
    float wetness(int x, int y, int z, boolean vibrant) {
        float damp = damp(x, y, z);
        return living(vibrant ? Math.max(damp, 0.70f) : damp, x, y, z);
    }

    private float damp(int x, int y, int z) {
        return between(this.rain, x, z) * TerraIceSystem.smooth(DRY_BELOW, GREEN_ABOVE, y);
    }

    private float living(float damp, int x, int y, int z) {
        return 0.75f * damp + 0.45f * this.n.noise3(x / 31f + 811.3f, y / 21f - 92.8f, z / 31f + 45.6f);
    }

    /** 1 in the few places, a cave or two wide, where ordinary caves are green, 0 in all others. */
    static float green(NoiseGenerator n, int x, int y, int z) {
        return TerraIceSystem.smooth(GREEN_PLACE, GREEN_PLACE + 0.12f, n.noise3(x / 140f - 611.8f, y / 80f + 27.4f, z / 140f + 354.9f));
    }

    /** Where flowstone lies: smooth bodies about a dozen blocks wide, taller than they are wide. */
    static float flowCover(NoiseGenerator n, int x, int y, int z) {
        return n.noise3(x / 13f - 419.7f, y / 17f + 63.1f, z / 13f + 158.3f);
    }

    /** The kind of flowstone at a place: light, with layers that run through all of a cave, and an amber heart where the cover is thickest. */
    static BlockState flowstone(NoiseGenerator n, int x, int y, int z, float cover) {
        float layer = (y + 4f * n.noise2(x / 40f - 12.9f, z / 40f + 640.2f)) / 14f;
        if (layer - Mth.floor(layer) < 0.15f) return state(TerraRockCaveBlocks.BANDED_FLOWSTONE, Blocks.SMOOTH_SANDSTONE);
        return cover > 0.44f ? state(TerraRockCaveBlocks.AMBER_FLOWSTONE, Blocks.CUT_SANDSTONE) : state(TerraRockCaveBlocks.FLOWSTONE, Blocks.SANDSTONE);
    }

    private static BlockState state(RegistryObject<Block> block, Block standIn) { // the second block stands in where Terra's are not registered (unit tests)
        return (block.isPresent() ? block.get() : standIn).defaultBlockState();
    }

    /**
     * The block of a cave face, or null where the rock stays as it is.
     *
     * @param floor the face looks up
     * @param wall  the face looks sideways
     * @param k     blocks behind the face, 1 is the face itself
     * @param now   the block that is there
     */
    BlockState material(boolean vibrant, boolean floor, boolean wall, int k, int x, int y, int z, BlockState now) {
        Rock rock = TerraRockCaveBlocks.rockOf(now);
        // the deepslate begins everywhere at y=0: in the caves its edge goes up and down instead of round them in a straight line
        if (rock != null && !rock.deep() && y >= 0 && y < DEEP_EDGE && y < DEEP_EDGE * (0.5f + 0.7f * this.n.noise3(x / 15f + 77.9f, y / 6f, z / 15f - 410.2f))) {
            BlockState there = material(vibrant, floor, wall, k, x, y, z, TerraRockCaveBlocks.rockOf(TerraColumns.DEEPSLATE));
            return there == null && k <= 2 ? TerraColumns.DEEPSLATE : there;
        }
        return material(vibrant, floor, wall, k, x, y, z, rock);
    }

    private BlockState material(boolean vibrant, boolean floor, boolean wall, int k, int x, int y, int z, Rock rock) {
        float cover = flowCover(this.n, x, y, z);
        if (floor) {
            float patch = this.n.noise3(x / 9f + 71.4f, y / 6f, z / 9f - 233.9f), life = life(x, y, z, vibrant);
            if (life > WET && patch > (vibrant ? 0.04f : 0.14f) - 0.35f * (life - WET)) return k == 1 ? Blocks.MOSS_BLOCK.defaultBlockState() : null;
            if (rock == null) return null; // gravel and dirt that lie there already
            if (patch < -0.24f) return k <= 2 ? rock.gravel() : null;
            if (rock.carbonate() && cover > FLOW + 0.10f) return flowstone(this.n, x, y, z, cover);
            return k == 1 && rubble(x, y, z) > 0.36f ? broken(rock, life) : null;
        }
        if (rock == null) return null;
        if (rock.carbonate() && cover > FLOW) return flowstone(this.n, x, y, z, cover);
        if (rock.deep() && cover > 0.50f) return Blocks.CALCITE.defaultBlockState();
        if (k > 1 || rubble(x, y, z) < 0.36f) return null;
        return broken(rock, wall ? life(x, y, z, vibrant) : 0f);
    }

    /** Where the rock is broken: zones about ten blocks wide through floor, wall and roof. */
    private float rubble(int x, int y, int z) {
        return this.n.noise3(x / 11f + 930.6f, y / 9f - 17.7f, z / 11f + 381.2f);
    }

    private static BlockState broken(Rock rock, float life) {
        return life > WET - 0.10f && rock.mossy() != null ? rock.mossy() : rock.cobble();
    }

    /** Where a floor holds a pool: a block that every side and the block below keep in, so the water cannot flow. */
    boolean pool(int x, int y, int z, boolean vibrant) {
        return this.n.noise3(x / 8f - 55.5f, y / 5f + 18.2f, z / 8f + 702.4f) > (vibrant ? 0.34f : 0.46f) && wetness(x, y, z, vibrant) > WET - 0.15f;
    }

    /** True when all four sides and the block below are water or whole blocks. */
    static boolean held(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
        for (Direction d : Direction.values()) {
            if (d == Direction.UP) continue;
            BlockState s = level.getBlockState(pos.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()));
            if (s.is(Blocks.WATER) && s.getValue(LiquidBlock.LEVEL) == 0) continue;
            if (s.isAir() || !s.getFluidState().isEmpty() || !s.isCollisionShapeFullBlock(level, pos)) return false;
        }
        return true;
    }

    static boolean falls(BlockState s) {
        return s.getBlock() instanceof FallingBlock;
    }

    /** True for a block that a falling block can lie on. */
    static boolean carries(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced();
    }
}
