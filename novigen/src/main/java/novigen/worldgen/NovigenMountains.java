package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * Procedural mountain-range heightfield inspired by alpine massifs, glacial spires &amp; cirques,
 * pyramidal arêtes, stepped escarpment plateaus, and asymmetric fault-scarp ridges.
 *
 * <p>Every range is uniquely shaped by multi-scale domain warping and regional geological style
 * noise blended with local climate so different biomes favor different mountain forms without
 * ever repeating a fixed template.
 */
public final class NovigenMountains {

    private NovigenMountains() {}

    public enum Archetype {
        ALPINE_MASSIF,
        GLACIAL_SPIRES,
        PYRAMIDAL_ARETES,
        ESCARPMENT_MESA,
        FAULT_SCARP
    }

    private static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float x) {
        return Math.max(0.0f, Math.min(1.0f, x));
    }

    private static float ridged(NoiseGenerator n, float x, float z) {
        return 1.0f - Math.abs(n.noise2(x, z));
    }

    // ------------------------------------------------------------------------------------------------------------
    // Range placement. Ranges sit on a jittered grid so their spacing is controlled: MID ranges (the ordinary mountains)
    // lie 2000-4000 blocks apart and differ a lot in length, width and height; HIGH ranges (GT:NH's mountain chains, see chainElevation) lie 6000-8000 blocks apart. Each cell holds one range, an oriented band with a random length, width and
    // peak strength, warped so it meanders. Everything is a pure function of position and the noise seed (shared with SeedGen).
    // ------------------------------------------------------------------------------------------------------------

    private static final int MID_CELL = 3000;
    private static final float MID_JITTER = 0.17f;   // centres 3000 +- 2 * 510 blocks apart on a grid axis: about 2000-4000
    private static final int HIGH_CELL = 7000;
    private static final float HIGH_JITTER = 0.07f;  // 7000 +- 2 * 490: about 6000-8000

    private static int seedBits(NoiseGenerator n) {
        return Float.floatToIntBits(n.noise2(1234.5f, -4321.25f));
    }

    private static int cellHash(int seed, int cx, int cz, int salt) {
        int h = seed ^ (cx * 0x27D4EB2F) ^ (cz * 0x165667B1) ^ (salt * 0x9E3779B1);
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return h;
    }

    private static float rnd(int h) {
        return (h & 0xFFFFFF) / 16777216.0f;
    }

    /**
     * Strength 0..1 of the nearest range of one tier at a point.
     *
     * @param cell    grid cell size in blocks
     * @param jitter  how far a range centre may move from its cell centre, as a fraction of the cell
     * @param minHalfLength, maxHalfLength, minHalfWidth, maxHalfWidth  range size limits in blocks
     * @param skip    chance that a cell has no range at all
     * @param warpAmp domain warp in blocks, so the bands meander
     */
    private static float tierMask(NoiseGenerator n, int wx, int wz, int salt, int cell, float jitter,
            float minHalfLength, float maxHalfLength, float minHalfWidth, float maxHalfWidth, float skip, float warpAmp) {
        float px = wx + n.noise2(wx * 0.0008f + 311.0f, wz * 0.0008f - 197.0f) * warpAmp
                + n.noise2(wx * 0.0031f - 53.0f, wz * 0.0031f + 91.0f) * warpAmp * 0.25f;
        float pz = wz + n.noise2(wx * 0.0008f - 523.0f, wz * 0.0008f + 743.0f) * warpAmp
                + n.noise2(wx * 0.0031f + 17.0f, wz * 0.0031f - 29.0f) * warpAmp * 0.25f;
        int seed = seedBits(n) + salt * 7919;
        int cx0 = (int) Math.floor(px / cell);
        int cz0 = (int) Math.floor(pz / cell);
        float edge = n.noise2(wx / 70.0f + 5.0f, wz / 70.0f - 9.0f) * 0.07f;
        float best = 0.0f;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = cx0 + dx;
                int cz = cz0 + dz;
                if (rnd(cellHash(seed, cx, cz, 1)) < skip) continue;
                float centreX = (cx + 0.5f + (rnd(cellHash(seed, cx, cz, 2)) - 0.5f) * 2.0f * jitter) * cell;
                float centreZ = (cz + 0.5f + (rnd(cellHash(seed, cx, cz, 3)) - 0.5f) * 2.0f * jitter) * cell;
                float angle = rnd(cellHash(seed, cx, cz, 4)) * 3.14159265f;
                float size = rnd(cellHash(seed, cx, cz, 5));
                float size2 = 0.5f * size + 0.5f * rnd(cellHash(seed, cx, cz, 6));
                float halfLength = lerp(minHalfLength, maxHalfLength, size);
                float halfWidth = lerp(minHalfWidth, maxHalfWidth, size2);
                float peak = 0.55f + 0.45f * size2;
                float ca = (float) Math.cos(angle);
                float sa = (float) Math.sin(angle);
                float rx = px - centreX;
                float rz = pz - centreZ;
                float u = rx * ca + rz * sa;
                float v = -rx * sa + rz * ca;
                float along = Math.max(0.0f, Math.abs(u) - halfLength);
                float d = (float) Math.sqrt(along * along + v * v) / halfWidth;
                d += edge;
                float infl = (1.0f - smooth(0.25f, 1.0f, d)) * peak;
                if (infl > best) best = infl;
            }
        }
        return best;
    }

    /** 0..1: the ordinary mountain ranges (mid tier). */
    private static float midRaw(NoiseGenerator n, int wx, int wz) {
        return tierMask(n, wx, wz, 1, MID_CELL, MID_JITTER, 350.0f, 1300.0f, 160.0f, 420.0f, 0.12f, 170.0f);
    }

    /** 0..1: the great mountain ranges (high tier), 6000-8000 blocks apart. */
    private static float highRaw(NoiseGenerator n, int wx, int wz) {
        return tierMask(n, wx, wz, 2, HIGH_CELL, HIGH_JITTER, 1500.0f, 2300.0f, 650.0f, 900.0f, 0.0f, 320.0f);
    }

    /** The mid-tier mask with the outer apron of a high range counted as mid mountains (foothills before the great peaks). */
    private static float midWithApron(float mid, float high) {
        return Math.max(mid, clamp01(high * 2.2f));
    }

    /**
     * 0..1 mountain-range envelope shared with {@link NovigenBiomeSource} and {@link NovigenTerrain}: the stronger of the
     * mid-tier ranges and the high-tier ranges (whose outer parts count as mid mountains).
     */
    public static float mountainMask(NoiseGenerator n, int wx, int wz) {
        float high = highRaw(n, wx, wz);
        return Math.max(midWithApron(midRaw(n, wx, wz), high), high);
    }

    /**
     * Selects the dominant local geological archetype based on regional style noise and climate.
     * Used by surface painting to match rock/snow behavior to the mountain type.
     */
    public static Archetype dominantArchetype(NoiseGenerator n, int wx, int wz, double temp, double rain) {
        float style = n.noise2(wx / 1400.0f + 19.0f, wz / 1400.0f - 73.0f);
        if (temp < -0.22) {
            return style > -0.15f ? Archetype.GLACIAL_SPIRES : Archetype.PYRAMIDAL_ARETES;
        }
        if (temp > 0.32 && rain < 0.05) {
            return style > 0.10f ? Archetype.ESCARPMENT_MESA : Archetype.FAULT_SCARP;
        }
        if (style < -0.35f) {
            return Archetype.FAULT_SCARP;
        }
        if (style < 0.05f) {
            return Archetype.ALPINE_MASSIF;
        }
        if (style < 0.45f) {
            return Archetype.PYRAMIDAL_ARETES;
        }
        return rain < 0.0 ? Archetype.ESCARPMENT_MESA : Archetype.GLACIAL_SPIRES;
    }

    /**
     * Computes additional mountain elevation above the rolling base terrain: the mid-tier range shape, plus on top of it
     * the great peaks where a high-tier range is (GT:NH's mountain chain terrain, {@link #chainElevation}).
     *
     * @param mountains {@link NovigenTerrain#mountainMask}, already parted along rivers
     */
    public static float mountainElevation(
            NoiseGenerator n,
            int wx,
            int wz,
            float mountains,
            float flat,
            double temp,
            double rain
    ) {
        if (mountains <= 0.0f) {
            return 0.0f;
        }
        float high = highRaw(n, wx, wz);
        float combined = Math.max(midWithApron(midRaw(n, wx, wz), high), high);
        float keep = combined > 1e-4f ? Math.min(1.0f, mountains / combined) : 0.0f; // river parting
        float midM = midWithApron(midRaw(n, wx, wz), high) * keep;
        float highM = high * keep;
        // inside a high range the mid shape is only the foothill base under the great peaks
        float midScale = 1.0f - 0.7f * smooth(0.25f, 0.8f, highM);
        float total = shapeElevation(n, wx, wz, midM, flat, temp, rain, 1.0f, 68.0f, 76.0f) * midScale;
        if (highM > 0.05f) {
            total += smooth(0.1f, 0.8f, highM) * chainElevation(n, wx, wz) * (1.0f - 0.78f * flat);
        }
        return total;
    }

    /** Worley (cellular) distance 0..1 at a point, standing in for GT:NH's CellNoise. */
    private static float worley(int seed, float x, float z) {
        int ix = (int) Math.floor(x);
        int iz = (int) Math.floor(z);
        float best = 4.0f;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                float px = ix + dx + rnd(cellHash(seed, ix + dx, iz + dz, 11));
                float pz = iz + dz + rnd(cellHash(seed, ix + dx, iz + dz, 12));
                float d = (x - px) * (x - px) + (z - pz) * (z - pz);
                if (d < best) best = d;
            }
        }
        return Math.min(1.0f, (float) Math.sqrt(best));
    }

    /**
     * The great ranges' terrain, ported from GT:NH 2.9 Realistic World Gen 2: its mountain chain biome (the highest
     * mountains of RWG2, which form where extreme climates meet) is TerrainHilly(width 230, strength 120, no lakes, base
     * height 120). The height above the normal land (base 67) is 53 plus: small bumps (noise at 1/20 and 1/7), a mountain
     * term m = (noise(x/230) * 120)^2 / 35 (so only the strong parts of the noise rise, steeply, softened above 70 by
     * 1/2.5), smooth roughening (noise at 1/30 and 1/8, scaled by the height), and cell-noise crags (1/30) that grow
     * with height up to 25 blocks. Scaled by 0.8 to stay under the 320 block build limit.
     */
    private static float chainElevation(NoiseGenerator n, int wx, int wz) {
        float h = n.noise2(wx / 20.0f, wz / 20.0f) * 2.0f + n.noise2(wx / 7.0f, wz / 7.0f) * 0.8f;
        float m = n.noise2(wx / 230.0f + 640.0f, wz / 230.0f - 290.0f) * 120.0f;
        m *= m / 35.0f;
        m = m > 70.0f ? 70.0f + (m - 70.0f) / 2.5f : m;
        float st = Math.min(20.0f, m * 0.7f);
        float c = worley(seedBits(n) + 31, wx / 30.0f, wz / 30.0f) * (5.0f + st);
        float sm = n.noise2(wx / 30.0f, wz / 30.0f) * 8.0f + n.noise2(wx / 8.0f, wz / 8.0f);
        sm *= Math.min(2.5f, (m + 10.0f) / 20.0f);
        m += sm;
        m += c;
        return 0.8f * (53.0f + h + m);
    }

    /**
     * One tier's elevation: the range archetypes evaluated at {@code sc} times the feature size.
     *
     * @param baseHeight, heightVariation  the range height is baseHeight plus up to heightVariation, scaled by the mask
     */
    private static float shapeElevation(
            NoiseGenerator n,
            int wxi,
            int wzi,
            float mountains,
            float flat,
            double temp,
            double rain,
            float sc,
            float baseHeight,
            float heightVariation
    ) {
        if (mountains <= 0.0f) {
            return 0.0f;
        }
        float wx = wxi / sc;
        float wz = wzi / sc;

        // Multi-scale domain warp unique to each range
        float fx = wx + n.noise2(wx * 0.0014f + 713.0f, wz * 0.0014f - 291.0f) * 135.0f;
        float fz = wz + n.noise2(wx * 0.0014f - 1337.0f, wz * 0.0014f + 4021.0f) * 135.0f;
        float gx = fx + n.noise2(wx * 0.0055f + 97.0f, wz * 0.0055f + 211.0f) * 28.0f;
        float gz = fz + n.noise2(wx * 0.0055f - 313.0f, wz * 0.0055f - 89.0f) * 28.0f;

        // Core ridged octaves
        float r1 = ridged(n, fx / 195.0f, fz / 195.0f);
        float r2 = ridged(n, gx / 88.0f + 55.0f, gz / 88.0f - 23.0f);
        float r3 = ridged(n, gx / 38.0f - 7.0f, gz / 38.0f + 19.0f);
        float flutes = ridged(n, gx / 17.0f + 131.0f, gz / 17.0f - 67.0f);

        // Erosion gullies radiating down flanks
        float gully = Math.abs(n.noise2(gx / 28.0f + 401.0f, gz / 28.0f - 277.0f));
        float gullyCarve = (1.0f - smooth(0.0f, 0.35f, gully)) * 0.18f;

        // 1. Alpine Massif: strong central crest + buttresses + carved gullies
        float alpineShape = (r1 * r1 * 0.56f + r2 * r2 * 0.28f * (0.35f + r1) + r3 * r3 * 0.11f + flutes * 0.05f);
        alpineShape = Math.max(0.0f, alpineShape - gullyCarve * (1.0f - r1 * 0.5f));

        // 2. Glacial Spires & Cirque: towering fluted vertical spires + high snow cirque bowls
        float spirePeak = (float) Math.pow(clamp01(r1 * 0.68f + r2 * 0.32f), 1.95)
                + flutes * flutes * 0.13f * smooth(0.35f, 0.85f, r1);
        float cirqueRaw = clamp01(0.5f + 0.5f * n.noise2(fx / 150.0f - 210.0f, fz / 150.0f + 330.0f));
        float cirqueBowl = smooth(0.52f, 0.88f, cirqueRaw) * smooth(0.25f, 0.70f, mountains) * (1.0f - r1 * 0.55f);
        float spireShape = Math.max(0.12f, spirePeak - cirqueBowl * 0.38f);

        // 3. Pyramidal Horn & Aretes: sharp intersecting ridge spines
        float arete = Math.min(r1, r2) * 0.55f + (r1 * r2) * 0.45f;
        float hornShape = (float) Math.pow(clamp01(arete * 0.78f + r3 * 0.22f), 1.35)
                + flutes * 0.06f - gullyCarve * 0.65f;
        hornShape = Math.max(0.0f, hornShape);

        // 4. Escarpment & Mesa Massif: stepped/flat-topped rock walls with fluted cliffs
        float rawMesa = clamp01(r1 * 0.65f + r2 * 0.25f + r3 * 0.10f);
        float mesaSteps = 3.5f;
        float scaledMesa = rawMesa * mesaSteps;
        float floorMesa = (float) Math.floor(scaledMesa);
        float fracMesa = scaledMesa - floorMesa;
        float steppedMesa = (floorMesa + smooth(0.18f, 0.52f, fracMesa)) / mesaSteps;
        float mesaShape = lerp(rawMesa, steppedMesa, 0.72f) + flutes * 0.05f * (1.0f - fracMesa);

        // 5. Fault Scarp Ridge: asymmetric back-slope vs sheer jagged drop-off
        float dirAngle = n.noise2(wx / 1100.0f + 88.0f, wz / 1100.0f - 44.0f) * 3.14159f;
        float dx = (float) Math.cos(dirAngle);
        float dz = (float) Math.sin(dirAngle);
        float asym = n.noise2((fx + dx * 28.0f) / 180.0f, (fz + dz * 28.0f) / 180.0f)
                - n.noise2((fx - dx * 28.0f) / 180.0f, (fz - dz * 28.0f) / 180.0f);
        float scarpDrop = smooth(-0.10f, 0.35f, asym);
        float faultShape = lerp(alpineShape * 0.75f, Math.max(0.0f, r1 * 0.70f + r2 * 0.22f - scarpDrop * 0.48f), 0.85f)
                + flutes * 0.07f * scarpDrop;

        // Blend archetypes smoothly by regional style noise and climate
        float style = clamp01(0.5f + 0.5f * n.noise2(wx / 1400.0f + 19.0f, wz / 1400.0f - 73.0f));
        float coldBias = smooth(-0.05f, -0.40f, (float) temp);
        float aridBias = smooth(0.15f, 0.50f, (float) temp) * (1.0f - smooth(-0.10f, 0.25f, (float) rain));

        float tempBlend = lerp(alpineShape, hornShape, smooth(0.20f, 0.60f, style));
        tempBlend = lerp(tempBlend, faultShape, smooth(0.65f, 0.92f, style));
        float coldBlend = lerp(hornShape, spireShape, 0.65f + 0.35f * style);
        float aridBlend = lerp(mesaShape, faultShape, smooth(0.45f, 0.85f, style));

        float shape = lerp(tempBlend, coldBlend, coldBias);
        shape = lerp(shape, aridBlend, aridBias);

        // Tall, monumental mountain relief (65..145 blocks above foothills)
        float rangeHeight = baseHeight + (n.noise2(wx / 680.0f - 4.0f, wz / 680.0f + 8.0f) * 0.5f + 0.5f) * heightVariation;
        float m = (float) Math.pow(mountains, 1.18);
        return m * (0.20f + 0.80f * shape) * rangeHeight * (1.0f - 0.78f * flat);
    }

    /**
     * 0..1 hint for snow/scree accumulation in gullies and glacial cirques.
     */
    public static float cirqueOrGullyFactor(NoiseGenerator n, int wx, int wz) {
        float fx = wx + n.noise2(wx * 0.0014f + 713.0f, wz * 0.0014f - 291.0f) * 135.0f;
        float fz = wz + n.noise2(wx * 0.0014f - 1337.0f, wz * 0.0014f + 4021.0f) * 135.0f;
        float cirqueRaw = clamp01(0.5f + 0.5f * n.noise2(fx / 150.0f - 210.0f, fz / 150.0f + 330.0f));
        float gully = 1.0f - smooth(0.0f, 0.30f, Math.abs(n.noise2(fx / 28.0f + 401.0f, fz / 28.0f - 277.0f)));
        return clamp01(smooth(0.50f, 0.85f, cirqueRaw) * 0.65f + gully * 0.55f);
    }
}
