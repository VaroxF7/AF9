package novigen.worldgen;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import novigen.util.NoiseGenerator;

/**
 * The Badlands as the lead-in to the big canyon country: on the outer part of a canyon region (canyon mask {@link #CORE_START} and below) the
 * ground is dry savanna with tilted, ragged strata of white, yellow, orange, red, brown and pink terracotta laid bare on every slope and in
 * patches on the flats, with real soil (grass, coarse dirt) between them so acacia groves can stand there. Further in the mask rises into the canyon
 * proper ({@link NovigenColumns#paintCanyon}), whose mesa tops carry few trees.
 *
 * <p>Pure functions of the world noise and the position, so the real chunks and SeedGen paint the same ground.</p>
 */
public final class NovigenBadlandsLeadIn {

    private NovigenBadlandsLeadIn() {}

    /** Canyon mask from which the canyon proper (and its sparse trees) takes over. */
    public static final float CORE_START = 0.62f;

    private static final BlockState[] PALETTE = {
            Blocks.WHITE_TERRACOTTA.defaultBlockState(), Blocks.YELLOW_TERRACOTTA.defaultBlockState(),
            Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(),
            Blocks.RED_TERRACOTTA.defaultBlockState(), Blocks.BROWN_TERRACOTTA.defaultBlockState(),
            Blocks.PINK_TERRACOTTA.defaultBlockState(), Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState(),
            Blocks.TERRACOTTA.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState()
    };
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState RED_SAND = Blocks.RED_SAND.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();

    /** 0 on the canyon core, 1 on the outer lead-in (smooth), for tree density and the like. */
    public static float leadInFactor(float canyonVal) {
        float t = Math.max(0.0f, Math.min(1.0f, (CORE_START - 0.12f - canyonVal) / 0.14f));
        return t * t * (3.0f - 2.0f * t);
    }

    /** The terracotta layer at height {@code y} of the column: tilted (the layers dip across the land), warped and of uneven thickness. */
    static BlockState stratum(NoiseGenerator noise, int wx, int wz, int y) {
        float tilt = wx * 0.045f - wz * 0.03f;
        float warp = noise.noise2(wx / 70.0f + 7.0f, wz / 70.0f - 3.0f) * 9.0f + noise.noise2(wx / 17.0f, wz / 17.0f) * 1.6f;
        float h = y + tilt + warp;
        int band = (int) Math.floor(h / 2.6f + noise.noise1(h / 11.0f) * 1.8f);
        int hash = band * 0x9E3779B1;
        hash ^= hash >>> 15;
        hash *= 0x85EBCA6B;
        hash ^= hash >>> 13;
        return PALETTE[(hash & 0x7fffffff) % PALETTE.length];
    }

    public static void paint(NovigenColumns.Column col, NoiseGenerator noise, int wx, int wz, int topY, int maxDiff, int seaLevel, int minY,
            float canyonVal, float detailNoise) {
        boolean underWater = topY < seaLevel + 1;
        float patch = noise.noise2(wx / 21.0f + 31.0f, wz / 21.0f - 11.0f) + detailNoise * 0.35f;
        boolean cliff = maxDiff >= 2;
        int soil = 3;
        BlockState top;
        if (underWater) {
            top = SAND;
        } else if (cliff) {
            top = null; // bare strata
        } else if (patch > 0.38f) {
            top = null; // clay patch: the stratum shows through
        } else if (patch > 0.22f) {
            top = RED_SAND;
        } else if (patch < -0.5f) {
            top = COARSE;
        } else {
            top = GRASS;
        }
        int depth = 0;
        for (int y = topY; y >= Math.max(minY + 1, topY - 24); y--) {
            BlockState cur = col.get(y);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            BlockState out;
            if (top != null && depth == 0) {
                out = top;
            } else if (top != null && depth < soil && !underWater) {
                out = top == RED_SAND ? Blocks.TERRACOTTA.defaultBlockState() : DIRT;
            } else if (underWater && depth < 3) {
                out = SAND;
            } else {
                out = stratum(noise, wx, wz, y);
            }
            col.set(y, out);
            depth++;
        }
    }
}
