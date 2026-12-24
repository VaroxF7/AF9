package novigen.worldgen;

import novigen.config.NovigenConfig;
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
        // rounded |v| (hyperbola): the crest is a smooth cap, not a knife edge, so ridges keep a believable width
        float v = n.noise2(x, z);
        return 1.0f - (float) Math.sqrt(v * v + 0.0144f) + 0.04f;
    }

    /**
     * 0..1 mountain-range envelope shared with {@link NovigenBiomeSource} and {@link NovigenTerrain}.
     * Uses warped multi-scale ridged noise so ranges meander organically with wide foothill aprons.
     */
    public static float mountainMask(NoiseGenerator n, int wx, int wz) {
        // the Tectonic and Terralith styles (NovigenTectonics.style) have bigger massifs: every length of the blob is scaled, the coverage is not
        float k = NovigenConfig.tectonicTerrain ? NovigenTectonics.massifScale() : 1.0f;
        float wx1 = wx + n.noise2(wx * 0.00095f / k + 311.0f, wz * 0.00095f / k - 197.0f) * 180.0f * k;
        float wz1 = wz + n.noise2(wx * 0.00095f / k - 523.0f, wz * 0.00095f / k + 743.0f) * 180.0f * k;
        if (NovigenConfig.tectonicTerrain) {
            // ragged outline: a second, tighter warp and lobes, so a massif has arms, bays and spurs and not the smooth oval of one blob
            wx1 += n.noise2(wx / (170.0f * k) + 53.0f, wz / (170.0f * k) - 29.0f) * 75.0f * k;
            wz1 += n.noise2(wx / (170.0f * k) - 97.0f, wz / (170.0f * k) + 61.0f) * 75.0f * k;
        }
        // Isolated massifs, never continuous regions: blobs of a few hundred blocks (the biggest allowed is about 500 across)
        // surrounded by plenty of lowland. Only the strongest peaks of this noise rise at all.
        float blob = n.noise2(wx1 / (480.0f * k) + 41.0f, wz1 / (480.0f * k) - 83.0f) * 0.74f + n.noise2(wx1 / (200.0f * k) - 9.0f, wz1 / (200.0f * k) + 61.0f) * 0.26f;
        if (NovigenConfig.tectonicTerrain) {
            blob += n.noise2(wx1 / (95.0f * k) - 301.0f, wz1 / (95.0f * k) + 17.0f) * 0.11f;
        }
        if (NovigenConfig.tectonicTerrain) {
            // the Emerald region (cold or not, the biome decides) is the biggest of the ranges: its footprint grows where the region noise is high
            // and the region's own strength joins the blobs into one continuous massif, so an Emerald range is a huge range and not a few
            // separate peaks with lowland between them
            float eg = emeraldRegionWeight(n, wx, wz);
            blob += EMERALD_MASSIF * eg;
            // the Ruby Ranges region likewise joins its massifs into a range (a little less than the Emerald one)
            float rg = rubyRegionWeight(n, wx, wz);
            blob += RUBY_MASSIF * rg;
            return smooth(0.40f - (0.07f + EMERALD_APRON) * eg - RUBY_APRON * rg, 0.62f - 0.05f * eg - 0.03f * rg, blob);
        }
        return smooth(0.40f, 0.62f, blob);
    }

    /**
     * Emerald Mountains region noise (-1..1), a few hundred blocks per cell so a whole massif is either emerald or not. Shared by the biome
     * source (which turns it into the biome) and the terrain (which turns it into the taller, rounder shape), so both always agree.
     */
    // Only the strongest part of the region noise is emerald (about a third of the ground), so plenty of ranges stay ordinary mountains.
    // The terrain shape fades in from EDGE0 to EDGE1 and the biome starts at BIOME_MIN, inside that fade, so the rock is already ridged where the biome begins.
    static final float EMERALD_EDGE0 = 0.12f, EMERALD_EDGE1 = 0.40f, EMERALD_BIOME_MIN = 0.22f;
    /**
     * Length scale of the region noise in blocks. 950 made regions smaller than one massif (the massif blobs are about 1700 blocks with the
     * Tectonic style), so a range was only partly Emerald and the biome came out in patches of under a square kilometre: Janne (2026-12-17) found
     * no huge Emerald Mountains at all. At 1900 one region holds a whole range of several kilometres.
     */
    static final float EMERALD_REGION_SCALE = 1900.0f;
    /** How much the region adds to the massif noise of the mountain mask: the region's core is mountain country all the way across. */
    static final float EMERALD_MASSIF = 0.34f;
    /**
     * The climate the Emerald Mountains need: the terrain shape fades in from COLD_EDGE0 to COLD_EDGE1 (temperature falling) and the biome
     * stands below BIOME_MAX_TEMP. They used to be cold-only (below -0.12, a third of the land), which together with the region and the massif
     * left almost nothing; alpine ranges belong in cool and temperate country too (spruce and grass at the foot, snow on the summits, whose snow
     * line follows the climate). Warm (savanna, desert, jungle) climates never get them.
     */
    static final float EMERALD_COLD_EDGE0 = 0.20f, EMERALD_COLD_EDGE1 = 0.06f, EMERALD_BIOME_MAX_TEMP = 0.16f;
    /** In the Emerald region the biome already starts on the upper foothills (mountain strength above this), so the range reads as one big range. */
    public static final float EMERALD_BIOME_RIDGE = 0.18f;
    // Gentle Emerald flanks: whole blocks on a face steeper than about one block per block read as chunky saw teeth, so the ranges are wide for
    // their height (nine tenths of the flank columns stay under about 0.8 blocks per block; only the crests and a few faces are steeper). These
    // numbers are mirrored in mountains.cl.
    /** The Emerald shape (ridges, spurs, gullies, crags) is this much wider than its own noise scales: main ridges on a noise scale of about 800 blocks before WIDEN. */
    static final float EMERALD_BREADTH = 3.4f;
    /** How far the foot of the mountain mask reaches out in the Emerald region, so the range climbs over a longer apron. */
    static final float EMERALD_APRON = 0.19f;
    /** The shape is fully Emerald from this region noise and this temperature on, so the biome's own ground has the gentle shape and not half of the other ranges. */
    static final float EMERALD_SHAPE_EDGE1 = 0.30f, EMERALD_SHAPE_COLD = 0.115f;
    /** How far the relief is evened out toward {@link #EMERALD_EVEN_LEVEL}. */
    /** How far (skeleton units) the valley floor rises from the middle of a basin to the foot of a ridge. */
    static final float EMERALD_FLOOR_CLIMB = 0.32f;
    static final float EMERALD_EVEN = 0.0f, EMERALD_EVEN_LEVEL = 0.26f;
    /** The teeth of broken rock on the high ground are not widened as much as the rest (and are a little taller), so the crests stay ragged. */
    static final float EMERALD_TOOTH_FINENESS = 2.0f, EMERALD_TOOTH_HEIGHT = 0.12f;
    /** Extra range height of the Emerald Mountains (it keeps the summits about as high as the narrow, steep shape had them). */
    static final float EMERALD_LIFT = 1.0f;
    /** The envelope exponent is lowered by this share, so the apron starts to climb earlier and the upper flank less abruptly. */
    static final float EMERALD_RAMP = 0.12f;
    /** How much higher an Emerald column may stand above the slope limiter's rings: 1 + this (the crests stay crests, without the walls under them). */
    static final float EMERALD_CREST_ALLOWANCE = 4.0f;

    /** How far from the coast (blocks) an Emerald range starts to rise and where it has full strength (see NovigenTerrain.coastFade). */
    static final float EMERALD_COAST_NEAR = 40.0f, EMERALD_COAST_FULL = 480.0f;

    // Ruby Ranges (Janne 2026-12-24): the pre-emerald mountain type, a long range of spiky ridged peaks with snow bowls and dark rock veined with
    // ruby red. Its own region noise (never inside the Emerald region), any climate but hot, lower than the Emerald Mountains.
    static final float RUBY_REGION_SCALE = 1500.0f;
    static final float RUBY_EDGE0 = 0.04f, RUBY_EDGE1 = 0.28f, RUBY_BIOME_MIN = 0.12f;
    static final float RUBY_MASSIF = 0.30f, RUBY_APRON = 0.12f;
    static final float RUBY_WARM_EDGE0 = 0.34f, RUBY_WARM_EDGE1 = 0.18f, RUBY_BIOME_MAX_TEMP = 0.26f;
    static final float RUBY_LIFT = 0.45f, RUBY_CREST_ALLOWANCE = 7.0f;
    /** The biome starts on the upper foothills of a Ruby range (mountain strength above this). */
    public static final float RUBY_BIOME_RIDGE = 0.18f;

    public static float rubyRegion(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / RUBY_REGION_SCALE + 611.0f, wz / RUBY_REGION_SCALE - 179.0f);
    }

    /** 0..1 strength of the Ruby region at a column (no climate); the Emerald region takes precedence, so the two never share ground. */
    static float rubyRegionWeight(NoiseGenerator n, int wx, int wz) {
        float r = smooth(RUBY_EDGE0, RUBY_EDGE1, rubyRegion(n, wx, wz));
        if (r <= 0.0f) return 0.0f;
        return r * (1.0f - smooth(EMERALD_EDGE0, EMERALD_SHAPE_EDGE1, emeraldRegion(n, wx, wz)));
    }

    /** 0..1 weight of the Ruby Ranges shape: the region and the cold-to-temperate climate gate. */
    static float rubyWeight(NoiseGenerator n, int wx, int wz, double temp) {
        return rubyRegionWeight(n, wx, wz) * smooth(RUBY_WARM_EDGE0, RUBY_WARM_EDGE1, (float) temp);
    }

    /** True where the biome source places the Ruby Ranges (the region noise high enough and no hot climate). */
    public static boolean isRubyRanges(NoiseGenerator n, int wx, int wz, double temp) {
        return temp < RUBY_BIOME_MAX_TEMP && rubyRegionWeight(n, wx, wz) > 0.5f && rubyRegion(n, wx, wz) > RUBY_BIOME_MIN;
    }

    /** 0..1 strength of the Emerald region at a column (no climate): the mountain mask and the coast fade grow with it. */
    static float emeraldRegionWeight(NoiseGenerator n, int wx, int wz) {
        return smooth(EMERALD_EDGE0, EMERALD_EDGE1, emeraldRegion(n, wx, wz));
    }

    public static float emeraldRegion(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / EMERALD_REGION_SCALE + 233.0f, wz / EMERALD_REGION_SCALE - 417.0f);
    }

    /** True where the biome source places the high Emerald Mountains (a cold to temperate climate and the region noise high enough). */
    public static boolean isEmeraldMountains(NoiseGenerator n, int wx, int wz, double temp) {
        return temp < EMERALD_BIOME_MAX_TEMP && emeraldRegion(n, wx, wz) > EMERALD_BIOME_MIN;
    }

    /**
     * 0..1 weight of the Emerald Mountains shape, fading in smoothly with the region noise and the cold, so the terrain changes shape
     * gradually across the edge of the region (never a step) and the foothills of an emerald range look like any other foothills.
     */
    static float emeraldWeight(NoiseGenerator n, int wx, int wz, double temp) {
        return smooth(EMERALD_EDGE0, EMERALD_EDGE1, emeraldRegion(n, wx, wz)) * smooth(EMERALD_COLD_EDGE0, EMERALD_COLD_EDGE1, (float) temp);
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
     * Erosion-style relief in 0..1: ridged multifractal where each octave is damped by the slope accumulated from the
     * coarser octaves (the trick behind "erosion noise"), so steep flanks stay smooth and clean while ridgelines
     * and spurs get the fine jagged detail. Gives long branching ridges and drainage-like valleys, not blobs.
     * Pure function of (noise, x, z) so SeedGen and the real chunks agree.
     */
    static float erodedRelief(NoiseGenerator n, float x, float z) {
        float sum = 0.0f;
        float norm = 0.0f;
        float amp = 0.5f;
        float freq = 1.0f / 330.0f;
        float gxAcc = 0.0f;
        float gzAcc = 0.0f;
        float ox = 0.0f;
        float oz = 0.0f;
        for (int o = 0; o < 5; o++) {
            float px = x * freq + ox;
            float pz = z * freq + oz;
            float v = ridged(n, px, pz);
            float e = 0.07f;
            float gx = (ridged(n, px + e, pz) - ridged(n, px - e, pz)) / (2.0f * e);
            float gz = (ridged(n, px, pz + e) - ridged(n, px, pz - e)) / (2.0f * e);
            gxAcc += gx * amp;
            gzAcc += gz * amp;
            float damp = 1.0f / (1.0f + 1.6f * (gxAcc * gxAcc + gzAcc * gzAcc));
            sum += amp * v * v * damp;
            norm += amp;
            freq *= 2.07f;
            amp *= 0.52f;
            ox += 17.3f;
            oz -= 11.9f;
        }
        return clamp01(sum / norm * 1.55f);
    }

    /**
     * 0..1 summit field: a few hundred blocks across, where several separate summits rise along the ridge lines.
     * Smooth (rounded ridged noise squared), so the peaks are tall and clearly separate but never needle spikes.
     */
    static float peakField(NoiseGenerator n, float x, float z) {
        float a = ridged(n, x / 140.0f + 301.0f, z / 140.0f - 157.0f);
        float b = ridged(n, x / 71.0f - 43.0f, z / 71.0f + 229.0f);
        float p = clamp01(a * 0.72f + b * 0.28f);
        return smooth(0.45f, 0.95f, p * p);
    }

    /** 0..1: narrow V-shaped gorge creases cut down through the range, the way streams cut their valleys. */
    static float gorgeCrease(NoiseGenerator n, float x, float z) {
        float wx = x + n.noise2(x / 210.0f + 5.0f, z / 210.0f - 9.0f) * 70.0f;
        float wz = z + n.noise2(x / 210.0f - 31.0f, z / 210.0f + 17.0f) * 70.0f;
        float v = n.noise2(wx / 150.0f + 77.0f, wz / 150.0f - 41.0f);
        float a = (float) Math.sqrt(v * v + 0.0064f) - 0.08f; // rounded bottom, no slot canyons
        return 1.0f - smooth(0.0f, 0.30f, a);
    }


    /** Sharper cousin of {@link #ridged}: the crest cap is a narrow ridge (an arête), so thin crests stand over broad flanks. */
    private static float arete(NoiseGenerator n, float x, float z) {
        float v = n.noise2(x, z);
        return Math.max(0.0f, 1.0f - ((float) Math.sqrt(v * v + 0.0009f) - 0.03f) * 1.35f);
    }

    /**
     * Smooth skeleton of the Emerald Mountains (about 0..1): long meandering main ridges with knife-edge crests, a second, tighter ridge set
     * running at another angle that only stands where it is close to a main ridge (so the crests fork into spurs which die out towards the
     * valleys), and a valley floor that rolls a little instead of being flat.
     */
    static float emeraldSkeleton(NoiseGenerator n, float x, float z) {
        float a = arete(n, x / 235.0f + 503.0f, z / 235.0f - 211.0f);
        // the second ridge set samples rotated coordinates, so it crosses the first one at an angle and not along it
        float u = x * 0.8f + z * 0.6f;
        float v = z * 0.8f - x * 0.6f;
        float b = arete(n, u / 105.0f - 87.0f, v / 150.0f + 391.0f);
        float main = a * a * (0.45f + 0.55f * a);
        float spur = b * b * (0.35f + 0.65f * b) * smooth(0.05f, 0.75f, a);
        float floor = 0.07f + 0.045f * n.noise2(x / 83.0f + 61.0f, z / 83.0f - 17.0f) + 0.015f * n.noise2(x / 27.0f - 5.0f, z / 27.0f + 71.0f);
        // the valley floors climb toward the ridges: lowest where the main ridge noise is farthest from its crest line, so no basin is a flat shelf
        float prox = 1.0f - smooth(0.0f, 1.0f, Math.abs(n.noise2(x / 235.0f + 503.0f, z / 235.0f - 211.0f)));
        floor += EMERALD_FLOOR_CLIMB * prox * (1.0f - main); // not on the crests themselves
        return floor + 0.58f * main + 0.30f * spur * (1.0f - 0.55f * main);
    }

    /** Spatial hash for the gully cells (unsigned arithmetic in the GPU kernel gives the same bits). */
    private static int gullyHash(int ix, int iz, int salt) {
        int h = (ix * 0x27d4eb2d) ^ (iz * 0x165667b1) ^ salt;
        h ^= h >>> 15;
        h *= 0x2c1b3c6d;
        h ^= h >>> 12;
        h *= 0x297a2d39;
        return h ^ (h >>> 15);
    }

    /**
     * One octave of gullies: stripes running across (dx, dz), blended from the cells around the point. Fed with the direction across the
     * slope, the stripes become furrows running downhill with sharp little spurs between them. out[0] is the height (-1..1), out[1] and
     * out[2] its slope, which the next octave adds to its own downhill direction, so the furrows branch.
     */
    private static void gullies(float px, float pz, float dx, float dz, int salt, float[] out) {
        int cx = (int) Math.floor(px);
        int cz = (int) Math.floor(pz);
        float sum = 0.0f, sx = 0.0f, sz = 0.0f, weights = 0.0f;
        for (int j = -1; j <= 2; j++) {
            for (int i = -1; i <= 2; i++) {
                int h = gullyHash(cx + i, cz + j, salt);
                float ox = px - (cx + i) - (h & 1023) / 1024.0f;
                float oz = pz - (cz + j) - ((h >>> 10) & 1023) / 1024.0f;
                float w = 1.0f - (ox * ox + oz * oz) / 2.25f;
                if (w <= 0.0f) {
                    continue;
                }
                w = w * w * w;
                float t = ox * dx + oz * dz;
                float f = t - (float) Math.floor(t);
                float q = Math.abs(f - 0.5f) * 2.0f; // 1 on the stripe crest, 0 in the furrow
                float wave = q * q * (2.0f - q * q * 0.35f) * 1.2f - 0.9f;
                float slope = (f < 0.5f ? -2.0f : 2.0f) * q * (4.0f - 1.4f * q * q) * 1.2f;
                sum += wave * w;
                sx += slope * dx * w;
                sz += slope * dz * w;
                weights += w;
            }
        }
        out[0] = sum / weights;
        out[1] = sx / weights;
        out[2] = sz / weights;
    }

    /**
     * The Emerald Mountains shape (0..1) for a column: the ridge skeleton of {@link #emeraldSkeleton}, taller summits where the peak field is
     * high, then three octaves of branching gullies cut down the flanks (strong on steep ground, fading out on the valley floors) and broken
     * rock along the high crests. Everything comes from seeded noise and a seeded hash, so no two massifs share a layout.
     */
    static float emeraldRidges(NoiseGenerator n, float fx, float fz, float eroded, float peaks, float crease) {
        // Janne 2026-12-20: big pointed massifs with spines, forking gullies, flat weathered crests (see NovigenAlpine); the old knife-ridge
        // skeleton (emeraldSkeleton and the gully cells above) is no longer used
        return clamp01(NovigenAlpine.shape(n, fx, fz));
    }

    // the parts of a column's elevation that depend on its position and mountain strength only (see prepare), by index
    private static final int ALPINE_BLEND = 0, SPIRE_BLEND = 1, ARID_BLEND = 2, NORTHERN = 3, TECTONIC = 4, ENVELOPED = 5,
            EMERALD_REGION = 6, EMERALD_SHAPE = 7, RANGE_HEIGHT = 8, RUBY_REGION = 9, RUBY_SHAPE = 10;
    /** How many numbers {@link #prepare} writes. */
    static final int PARTS = 11;

    /**
     * Computes additional mountain elevation above the rolling base terrain.
     */
    public static float mountainElevation(
            NoiseGenerator n,
            int wxReal,
            int wzReal,
            float mountains,
            float flat,
            double temp,
            double rain
    ) {
        if (mountains <= 0.0f) {
            return 0.0f;
        }
        float[] parts = new float[PARTS];
        prepare(n, wxReal, wzReal, mountains, parts, 0);
        return finish(parts, 0, flat, temp, rain);
    }

    /**
     * Everything of {@link #mountainElevation} that reads noise, none of which depends on the climate or the flatness: the slope limiter asks
     * for the same positions again and again with the climate of different columns, so these parts are worth keeping.
     */
    static void prepare(NoiseGenerator n, int wxReal, int wzReal, float mountains, float[] out, int at) {
        // The ranges are wider: the shape is sampled at the position divided by WIDEN, so every length of it (ridges, valleys, summits, the
        // warps) grows by that factor in both directions while the heights stay as they are. The mask (massif footprint) grows with it, see
        // NovigenTectonics.massifScale; the Emerald region noise stays in real coordinates, it is what the biome source reads.
        final float widen = NovigenConfig.tectonicTerrain ? NovigenTectonics.WIDEN : 1.0f;
        final float wx = wxReal / widen, wz = wzReal / widen;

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
        float tempBlend = lerp(alpineShape, hornShape, smooth(0.20f, 0.60f, style));
        tempBlend = lerp(tempBlend, faultShape, smooth(0.65f, 0.92f, style));
        float coldBlend = lerp(hornShape, spireShape, 0.65f + 0.35f * style);
        // Hot desert ranges are volcanic: broad cone massifs with a collapsed crater rim near the summit
        float cone = (float) Math.pow(clamp01(r1 * 0.62f + r2 * 0.38f), 1.7);
        float rim = 0.74f;
        float volcanicShape = cone > rim ? Math.max(0.30f, rim - (cone - rim) * 1.5f) : cone;
        float aridBlend = lerp(volcanicShape, lerp(mesaShape, faultShape, smooth(0.45f, 0.85f, style)), 0.25f);

        // Northern alpine character (Conquest-style): erosion-damped ridge networks with V gorges cut into them.
        // Replaces most of the archetype blob shape; the archetypes keep a share so spires/mesas still show up.
        float eroded = erodedRelief(n, fx, fz);
        // Tall multi-peak ranges: valleys stay broad and low, crests are pushed up into several distinct summits
        // (rugged ridge networks like the big alpine ranges in other terrain mods, written from scratch here).
        float peaks = peakField(n, fx, fz);
        float body = (float) Math.pow(eroded, 1.25f);
        eroded = clamp01(body * (0.80f + 0.55f * peaks) + 0.22f * peaks * smooth(0.30f, 0.75f, eroded));
        float crease = gorgeCrease(n, fx, fz) * smooth(0.12f, 0.55f, mountains);
        float northern = clamp01(eroded) - crease * (0.04f + 0.12f * (1.0f - eroded));
        // Minecraft 1.18+ style shaping (NovigenTectonics): long folded ridge and valley lines with rough crests replace most of the archetype
        // shapes, which read as made. The hot volcanic and mesa ranges keep their own shape, the Emerald Mountains below still blend on top.
        float tectonicEnvelope = 1.0f;
        float tectonicBlend = 0.0f;
        if (NovigenConfig.tectonicTerrain) {
            float tectonic = NovigenTectonics.mountainShape(n, fx, fz, mountains);
            tectonicBlend = tectonic * 0.85f + clamp01(eroded) * 0.15f;
            // outer slopes follow the ridges: the envelope shrinks along the valleys, never at the core of the range (mountains near 1)
            tectonicEnvelope = 1.0f - 0.7f * (1.0f - mountains) * (1.0f - NovigenTectonics.crestAgreement(n, fx, fz));
        }

        float emeraldRegionWeight = smooth(EMERALD_EDGE0, EMERALD_SHAPE_EDGE1, emeraldRegion(n, wxReal, wzReal)); // emeraldWeight without its cold half (in finish)
        float emeraldShape = 0.0f;
        if (emeraldRegionWeight > 0.0f) {
            emeraldShape = emeraldRidges(n, fx, fz, clamp01(eroded), peaks, crease);
        }

        float rubyRegionWeight = rubyRegionWeight(n, wxReal, wzReal);
        float rubyShape = 0.0f;
        if (rubyRegionWeight > 0.0f) {
            rubyShape = clamp01(NovigenAlpine.shape(n, fx, fz, 1));
        }
        out[at + RUBY_REGION] = rubyRegionWeight;
        out[at + RUBY_SHAPE] = rubyShape;
        out[at + ALPINE_BLEND] = tempBlend;
        out[at + SPIRE_BLEND] = coldBlend;
        out[at + ARID_BLEND] = aridBlend;
        out[at + NORTHERN] = northern;
        out[at + TECTONIC] = tectonicBlend;
        out[at + ENVELOPED] = (float) Math.pow(mountains * tectonicEnvelope, 1.18);
        out[at + EMERALD_REGION] = emeraldRegionWeight;
        out[at + EMERALD_SHAPE] = emeraldShape;
        // Tall, monumental mountain relief (65..145 blocks above foothills)
        out[at + RANGE_HEIGHT] = 128.0f + (n.noise2(wx / 680.0f - 4.0f, wz / 680.0f + 8.0f) * 0.5f + 0.5f) * 92.0f;
    }

    /** The elevation of a column with mountain strength above 0, from the parts {@link #prepare} wrote and the column's climate and flatness. */
    static float finish(float[] parts, int at, float flat, double temp, double rain) {
        float coldBias = smooth(-0.05f, -0.40f, (float) temp);
        float aridBias = smooth(0.15f, 0.50f, (float) temp) * (1.0f - smooth(-0.10f, 0.25f, (float) rain));
        float shape = lerp(parts[at + ALPINE_BLEND], parts[at + SPIRE_BLEND], coldBias);
        shape = lerp(shape, parts[at + ARID_BLEND], aridBias);
        shape = lerp(shape, Math.max(0.0f, parts[at + NORTHERN]), 0.90f * (1.0f - aridBias));
        if (NovigenConfig.tectonicTerrain) {
            float share = 0.85f * (1.0f - 0.7f * aridBias);
            shape = lerp(shape, parts[at + TECTONIC], share);
        }

        // Emerald Mountains (cold high mountain class): ridge networks with sharp, ragged crests (see emeraldRidges), the crests lifted above
        // the usual range height.
        // The mountain mask and the m^1.18 ramp still build the range up from foothills, so nothing here can spike at a coast or edge.
        float emerald = parts[at + EMERALD_REGION] * smooth(EMERALD_COLD_EDGE0, EMERALD_SHAPE_COLD, (float) temp);
        if (emerald > 0.0f) {
            shape = lerp(shape, parts[at + EMERALD_SHAPE], 0.95f * emerald);
            shape = lerp(shape, EMERALD_EVEN_LEVEL, EMERALD_EVEN * emerald);
        }

        // Ruby Ranges: spiky ridged peaks, lower than the Emerald Mountains
        float ruby = parts[at + RUBY_REGION] * smooth(RUBY_WARM_EDGE0, RUBY_WARM_EDGE1, (float) temp);
        if (ruby > 0.0f) {
            shape = lerp(shape, parts[at + RUBY_SHAPE], 0.95f * ruby);
        }

        float rangeHeight = parts[at + RANGE_HEIGHT];
        rangeHeight *= 1.0f + EMERALD_LIFT * emerald + RUBY_LIFT * ruby;
        if (NovigenConfig.tectonicTerrain) rangeHeight *= NovigenTectonics.rangeScale();
        float m = parts[at + ENVELOPED];
        if (emerald > 0.0f) m = (float) Math.pow(m, 1.0f - EMERALD_RAMP * emerald);
        // the foot of the shape: with the tectonic shaping the valleys between the crests drop close to the foothills (the range outline follows
        // the ridge lines and not just the mask), otherwise they stay a fifth of the range height up
        float foot = NovigenConfig.tectonicTerrain ? 0.07f : 0.20f;
        return m * (foot + (1.0f - foot) * shape) * rangeHeight * (1.0f - 0.78f * flat);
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
