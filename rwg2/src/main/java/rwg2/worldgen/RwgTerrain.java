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
 * Rivers are narrow, meander through a domain warp and only gently lower the surrounding ground; they fade out
 * inside mountain ranges so they never carve a ravine through them.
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

    /**
     * Distance-like value to the nearest river centreline: 0 on the centreline, grows linearly (about 1 per 150
     * blocks of noise gradient, so 0.02 is roughly 3 blocks).
     */
    private static float riverDistance(NoiseGenerator n, int wx, int wz) {
        float rx = warpX(n, wx, wz, 0.0021f, 90.0f);
        float rz = warpZ(n, wx, wz, 0.0021f, 90.0f);
        return Math.abs(n.noise2((rx + 4096) * 0.0032f, (rz - 4096) * 0.0032f));
    }

    /**
     * 0..1: 1 where a narrow river channel runs (and the surface should be water), 0 elsewhere. Used by the biome
     * source to place the river biome and by the surface builder.
     */
    public static float riverChannel(NoiseGenerator n, int wx, int wz) {
        float d = riverDistance(n, wx, wz);
        float mountains = mountainMask(n, wx, wz);
        float allowed = 1.0f - smooth(0.04f, 0.28f, mountains);
        float width = 0.020f + 0.012f * (n.noise2(wx / 520.0f + 99.0f, wz / 520.0f) * 0.5f + 0.5f);
        return (d < width ? 1.0f : 0.0f) * (allowed > 0.5f ? 1.0f : 0.0f);
    }

    /** Underground river field: <1 inside a channel (value = normalised distance from the centreline). */
    public static float undergroundRiverDistance(NoiseGenerator n, int wx, int wz) {
        float rx = warpX(n, wx, wz, 0.0034f, 140.0f);
        float rz = warpZ(n, wx, wz, 0.0034f, 140.0f);
        float v = Math.abs(n.noise2((rx - 9000) * 0.0036f, (rz + 6500) * 0.0036f));
        return v / 0.030f;
    }

    /** Floor Y of the underground river at this column. */
    public static int undergroundRiverFloor(NoiseGenerator n, int wx, int wz) {
        float v = n.noise2(wx / 1100.0f - 31.0f, wz / 1100.0f + 57.0f);
        return Math.round(-6.0f + v * 26.0f);
    }

    /** Computes the terrain surface height of a column. */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel) {
        return computeHeight(noise, continents, wx, wz, seaLevel, 0.0f);
    }

    /**
     * @param flat 0..1 flatness requested by the biome layer (smoothly interpolated, so there are no seams):
     *             flat biomes such as Terralith's shrublands and valleys damp the hills and the swell
     */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat) {
        // Warp the sampling position so ridges and hills do not line up along straight axes
        float fx = warpX(noise, wx, wz, 0.0011f, 120.0f);
        float fz = warpZ(noise, wx, wz, 0.0011f, 120.0f);

        // Roughness mask: 0 = open plains, 1 = broken hill country
        float roughness = smooth(-0.35f, 0.45f, noise.noise2(wx / 900.0f + 17.0f, wz / 900.0f - 91.0f)) * (1.0f - flat);

        // Rolling hills (fBm over three scales)
        float hills = noise.noise2(fx / 340.0f, fz / 340.0f) * 12.0f
                + noise.noise2(fx / 120.0f, fz / 120.0f) * 5.5f
                + noise.noise2(fx / 41.0f, fz / 41.0f) * 2.2f
                + noise.noise2(fx / 14.0f, fz / 14.0f) * 0.7f;
        float baseline = (noise.noise2(wx / 1500.0f, wz / 1500.0f) + 1.0f) * 0.5f * 14.0f; // 0..14 broad swell
        float landHeight = seaLevel + 4.0f + baseline * lerp(1.0f, 0.35f, flat)
                + hills * lerp(0.45f, 1.45f, roughness) * lerp(1.0f, 0.4f, flat);

        // Fine terracing of open land: gentle two-block steps, strongest on flat ground
        float flatness = 1.0f - smooth(0.2f, 0.9f, roughness);
        float terr = (landHeight - seaLevel) / 2.0f;
        float tFrac = terr - (float) Math.floor(terr);
        float stepped = ((float) Math.floor(terr) + smooth(0.25f, 0.75f, tFrac)) * 2.0f + seaLevel;
        landHeight = lerp(landHeight, stepped, 0.45f * flatness * (1.0f - smooth(0.1f, 0.4f, mountainMask(noise, wx, wz))));

        // Many small ponds in low open ground
        float pondNoise = noise.noise2(wx / 52.0f + 411.0f, wz / 52.0f - 173.0f)
                + noise.noise2(wx / 19.0f - 53.0f, wz / 19.0f + 29.0f) * 0.12f;
        float pond = smooth(0.50f, 0.68f, pondNoise) * (1.0f - smooth(seaLevel + 6.0f, seaLevel + 13.0f, landHeight));
        if (pond > 0.0f) {
            float basin = seaLevel - 2.0f - pond * 1.5f;
            landHeight = lerp(landHeight, Math.min(landHeight, basin), pond);
        }

        // Mountain ranges: ridged noise at several scales, terraced a little so ledges and shoulders form
        float mountains = mountainMask(noise, wx, wz);
        if (mountains > 0.0f) {
            float r1 = 1.0f - Math.abs(noise.noise2(fx / 260.0f, fz / 260.0f));
            float r2 = 1.0f - Math.abs(noise.noise2(fx / 105.0f + 55.0f, fz / 105.0f - 23.0f));
            float r3 = 1.0f - Math.abs(noise.noise2(fx / 44.0f - 7.0f, fz / 44.0f + 19.0f));
            r1 *= r1;
            r2 *= r2;
            r3 *= r3;
            float shape = r1 * 0.58f + r2 * 0.26f * (0.4f + r1) + r3 * 0.06f * r1;
            float peak = 28.0f + (noise.noise2(wx / 600.0f - 4.0f, wz / 600.0f + 8.0f) * 0.5f + 0.5f) * 40.0f;
            float m = (float) Math.pow(mountains, 1.35);
            float massif = m * (0.30f + 0.70f * shape) * (peak + 18.0f) * (1.0f - 0.8f * flat);
            // Faint terracing of the high parts
            float terrace = massif * 0.35f;
            float step = 5.0f;
            float terraced = (float) (Math.floor(terrace / step) * step + smooth(0.0f, 1.0f, (terrace % step) / step) * step);
            massif += (terraced - terrace) * 0.3f * smooth(0.45f, 0.9f, mountains);
            landHeight += massif;
        }

        // Rivers: valley first (gentle and wide), channel second (narrow)
        float riverD = riverDistance(noise, wx, wz);
        float allowed = 1.0f - smooth(0.04f, 0.28f, mountains);
        float valley = (1.0f - smooth(0.02f, 0.13f, riverD)) * allowed;
        float channelWidth = 0.020f + 0.012f * (noise.noise2(wx / 520.0f + 99.0f, wz / 520.0f) * 0.5f + 0.5f);
        float bank = (1.0f - smooth(channelWidth * 0.55f, channelWidth * 1.25f, riverD)) * allowed;
        float riverBed = seaLevel - 2.0f - (1.0f - smooth(0.0f, channelWidth, riverD)) * 1.0f;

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

            landHeight = applyRiver(landHeight, valley, bank, riverBed, seaLevel);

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
            landHeight = applyRiver(landHeight, valley, bank, riverBed, seaLevel);
        }

        return Math.round(landHeight);
    }

    private static float applyRiver(float landHeight, float valley, float bank, float riverBed, int seaLevel) {
        // Valley: pull high ground towards the water line, so the banks slope instead of dropping off a cliff
        if (valley > 0.0f) {
            float shoulder = seaLevel + 1.5f + Math.max(0.0f, landHeight - seaLevel) * 0.30f;
            landHeight = lerp(landHeight, Math.min(landHeight, shoulder), valley);
        }
        // Channel: narrow bed a couple of blocks under the water line
        if (bank > 0.0f) {
            landHeight = lerp(landHeight, riverBed, bank);
        }
        return landHeight;
    }
}
