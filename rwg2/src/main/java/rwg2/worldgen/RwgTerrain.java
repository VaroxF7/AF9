package rwg2.worldgen;

import rwg2.config.Rwg2Config;
import rwg2.util.ContinentalNoise;
import rwg2.util.NoiseGenerator;

/**
 * Shared heightfield maths for {@link RwgChunkGenerator} and {@link RwgBiomeSource}.
 *
 * <p>Terrain is built the way GT:NH's RWG2 builds it: a large-scale mountain mask selects ranges, and inside a
 * range the height is made of ridged noise at several scales (so peaks, shoulders and spurs differ), on top of
 * rolling hills whose roughness itself varies across the map, so flat plains sit next to hilly country.
 */
public final class RwgTerrain {

    private RwgTerrain() {}

    private static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Domain-warped 2D coordinates reused by several features. */
    private static float warpX(NoiseGenerator n, int wx, int wz, float scale, float amp) {
        return wx + n.noise2(wx * scale + 713.0f, wz * scale - 291.0f) * amp;
    }

    private static float warpZ(NoiseGenerator n, int wx, int wz, float scale, float amp) {
        return wz + n.noise2(wx * scale - 1337.0f, wz * scale + 4021.0f) * amp;
    }

    /** 0..1, how much a column belongs to a mountain range (shared with the biome source). */
    public static float mountainMask(NoiseGenerator n, int wx, int wz) {
        float ridgeRaw = 1.0f - Math.abs(n.noise2(wx / 700.0f, wz / 700.0f));
        return smooth(0.74f, 0.95f, ridgeRaw);
    }

    /** Computes the terrain surface height of a column. */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel) {
        // Warp the sampling position so ridges and hills do not line up along straight axes
        float fx = warpX(noise, wx, wz, 0.0011f, 120.0f);
        float fz = warpZ(noise, wx, wz, 0.0011f, 120.0f);

        // Roughness mask: 0 = open plains, 1 = broken hill country
        float roughness = smooth(-0.35f, 0.45f, noise.noise2(wx / 900.0f + 17.0f, wz / 900.0f - 91.0f));

        // Rolling hills (fBm over three scales)
        float hills = noise.noise2(fx / 340.0f, fz / 340.0f) * 12.0f
                + noise.noise2(fx / 120.0f, fz / 120.0f) * 5.5f
                + noise.noise2(fx / 41.0f, fz / 41.0f) * 2.2f
                + noise.noise2(fx / 14.0f, fz / 14.0f) * 0.7f;
        float baseline = (noise.noise2(wx / 1500.0f, wz / 1500.0f) + 1.0f) * 0.5f * 14.0f; // 0..14 broad swell
        float landHeight = seaLevel + 4.0f + baseline + hills * lerp(0.45f, 1.45f, roughness);

        // Mountain ranges: ridged noise at several scales, terraced a little so ledges and shoulders form
        float mountains = mountainMask(noise, wx, wz);
        if (mountains > 0.0f) {
            float r1 = 1.0f - Math.abs(noise.noise2(fx / 260.0f, fz / 260.0f));
            float r2 = 1.0f - Math.abs(noise.noise2(fx / 105.0f + 55.0f, fz / 105.0f - 23.0f));
            float r3 = 1.0f - Math.abs(noise.noise2(fx / 44.0f - 7.0f, fz / 44.0f + 19.0f));
            r1 *= r1;
            r2 *= r2;
            r3 *= r3;
            float shape = r1 * 0.58f + r2 * 0.30f * (0.4f + r1) + r3 * 0.12f * r1;
            float peak = 28.0f + (noise.noise2(wx / 600.0f - 4.0f, wz / 600.0f + 8.0f) * 0.5f + 0.5f) * 40.0f;
            float m = (float) Math.pow(mountains, 1.35);
            float massif = m * (0.30f + 0.70f * shape) * (peak + 18.0f);
            // Faint terracing of the high parts
            float terrace = massif * 0.35f;
            float step = 5.0f;
            float terraced = (float) (Math.floor(terrace / step) * step + smooth(0.0f, 1.0f, (terrace % step) / step) * step);
            massif += (terraced - terrace) * 0.6f * smooth(0.45f, 0.9f, mountains);
            landHeight += massif;
        }

        // River valley carving (unchanged from the original RWG2 port)
        float riverRaw = Math.abs(noise.noise2((wx + 4096) * 0.0014f, (wz - 4096) * 0.0014f));
        float riverBlend = Math.min(1.0f, riverRaw / 0.06f);
        riverBlend = riverBlend * riverBlend * (3.0f - 2.0f * riverBlend);

        if (continents != null) {
            int lx = wx + Rwg2Config.landmassOffsetX;
            int lz = wz + Rwg2Config.landmassOffsetZ;
            float coastDist = continents.getValue(lx, lz);
            if (coastDist < 0.0f) {
                float oceanDepth = Math.min(28.0f, (-coastDist) * 0.14f);
                return Math.round(seaLevel - 2.0f - oceanDepth + noise.noise2(wx / 150.0f, wz / 150.0f) * 1.5f);
            }
            if (coastDist < 96.0f) {
                float t = coastDist / 96.0f;
                t = t * t * (3.0f - 2.0f * t);
                float shoreHeight = seaLevel + 0.5f + noise.noise2(wx / 45.0f, wz / 45.0f) * 0.7f;
                landHeight = shoreHeight * (1.0f - t) + landHeight * t;
            }

            landHeight = (seaLevel - 3.0f) * (1.0f - riverBlend) + landHeight * riverBlend;

            // Volcano cone if near volcano center
            long packed = continents.getVolcanoCoordinates(lx, lz);
            if (packed != Long.MIN_VALUE) {
                float vx = ContinentalNoise.unpackVolcanoX(packed);
                float vz = ContinentalNoise.unpackVolcanoY(packed);
                double dist = Math.hypot(lx - vx, lz - vz);
                if (dist < ContinentalNoise.VOLCANO_RADIUS) {
                    double norm = 1.0 - (dist / ContinentalNoise.VOLCANO_RADIUS);
                    float cone = (float) (norm * norm * 85.0);
                    if (dist < 14.0) {
                        cone -= (float) ((14.0 - dist) * 1.4);
                    }
                    landHeight = Math.max(landHeight, seaLevel + 10.0f + cone);
                }
            }
        } else {
            landHeight = (seaLevel - 3.0f) * (1.0f - riverBlend) + landHeight * riverBlend;
        }

        return Math.round(landHeight);
    }
}
