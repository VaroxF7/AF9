package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * The kinds of ground the islands of the open sea are made of ({@link NovigenIslands.Relief}): for each one the height of a column over the sea level, from how far inland it lies.
 * Cliffs stand on the island's map of true distances, so a wall is as wide and high along a bay as round a cape; the noises only chip at it. Pure functions of position and island.
 */
final class NovigenIslandReliefs {

    /** A column of an island, as {@link NovigenIslands} measured it. One object per thread. */
    static final class Place {
        int x, z;
        /** Blocks from the shore; the same without its creases. */
        float shore, broad;
        /** How wide the beach is, and how high its sand lies here. */
        float beach, strand;
        /** 0 to 1: how much of a cliff the shore is, and how much of it is a sandy bay or a spit. */
        float bold, soft;
        /** How much of each relief of the island is here. */
        final float[] weight = new float[4];
        /** Set by the reliefs: how much of the place is standing rock. */
        float stone;
        /** Set by the mesas: whether the place lies on one. */
        boolean mesa;
        /** Half the width of the nearest stream. */
        float half;
    }

    private final NoiseGenerator n;

    NovigenIslandReliefs(NoiseGenerator noise) {
        this.n = noise;
    }

    float height(NovigenIslands.Relief relief, NovigenIslands.Site s, Place p) {
        return switch (relief) {
            case SPIRES -> spires(s, p);
            case TABLE -> table(s, p);
            case TERRACES -> terraces(s, p);
            case MESAS -> mesas(s, p);
            case STEPPED -> stepped(s, p);
            case HILLS -> hills(s, p);
        };
    }

    // ------------------------------------------------------------------ jungle hills with a ridge of rock spires

    private float spires(NovigenIslands.Site s, Place p) {
        int x = p.x, z = p.z;
        float k = s.scale, in = Math.max(0.0f, p.shore - p.beach * 0.6f);
        float wall = p.bold * smooth(0.6f, 4.0f, p.shore + chip(x, z)) * (6.0f + 7.0f * unit(x / 90.0f, z / 90.0f + s.own)) * Math.min(1.0f, 0.4f + k);
        float h = p.strand + wall + rise(in, 80.0f * k) * (6.0f + 13.0f * unit(x / 150.0f + s.own, z / 150.0f)) * s.tall * Math.min(1.0f, k + 0.15f) + swell(x, z) * smooth(6.0f, 40.0f, in);
        // the ridge winds through the island; its spires stand in rows and knots on it
        float ridge = 1.0f - Math.abs(noise((x + 34.0f * noise(x / 80.0f, z / 80.0f + 9.0f)) / (220.0f * k + 50.0f) + s.own, (z + 34.0f * noise(x / 80.0f - 7.0f, z / 80.0f)) / (220.0f * k + 50.0f)));
        float on = smooth(0.56f, 0.86f, ridge) * smooth(12.0f * k, 12.0f + 44.0f * k, p.broad);
        h += on * 17.0f * k * s.tall;
        if (on > 0.06f) {
            float up = Math.max(needles(s, x, z, 29.0f, 6.0f, 6.5f, 20.0f, 46.0f, 0.70f, 1), needles(s, x, z, 17.0f, 2.8f, 3.2f, 8.0f, 20.0f, 0.5f, 2));
            // a giant island has giant spires, with the others round their feet
            if (s.radius > 600.0f) up = Math.max(up * 0.75f, needles(s, x, z, 61.0f, 11.0f, 11.0f, 38.0f, 84.0f, 0.62f, 5));
            up *= (0.45f + 0.55f * Math.min(1.0f, k)) * (0.35f + 0.65f * on) * smooth(0.06f, 0.30f, on);
            if (up > 2.2f) p.stone = 1.0f;
            h += up;
        }
        if (wall > 3.0f && p.shore < 5.0f) p.stone = 1.0f;
        return h;
    }

    /**
     * Pinnacles on a jittered lattice of {@code cell} blocks: steep, ragged, each of several points, with a foot of fallen rock.
     *
     * @return the height of the one that stands here, 0 between them
     */
    private float needles(NovigenIslands.Site s, int x, int z, float cell, float thin, float thick, float low, float high, float share, int salt) {
        float fx = x + noise(x / 7.0f + 3.0f, z / 7.0f) * 1.7f, fz = z + noise(x / 7.0f, z / 7.0f - 11.0f) * 1.7f;
        int ci = (int) Math.floor(fx / cell), cj = (int) Math.floor(fz / cell);
        float best = 0.0f;
        for (int i = ci - 1; i <= ci + 1; i++) {
            for (int j = cj - 1; j <= cj + 1; j++) {
                long h = hash(s.hash + salt, i, j);
                if (part(h, 0) > share) continue;
                float r = thin + thick * part(h, 1), dx = fx - (i + 0.2f + 0.6f * part(h, 2)) * cell, dz = fz - (j + 0.2f + 0.6f * part(h, 3)) * cell;
                // longer one way than the other, like a blade
                float a = part(h, 4) * 6.2831853f, c = (float) Math.cos(a), d = (float) Math.sin(a), long_ = 1.0f + 0.7f * part(h, 0) / share;
                float q = dist((dx * c + dz * d) / long_, dz * c - dx * d) / r;
                if (q >= 1.7f) continue;
                float tall = low + (high - low) * part(h, 5);
                float up = q < 1.0f ? tall * (0.16f + 0.84f * (float) Math.pow(1.0f - q, 0.72)) * (0.84f + 0.3f * noise(x / 3.1f + 17.0f, z / 3.1f)) : tall * 0.16f * (1.7f - q) / 0.7f;
                if (up > best) best = up;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ a table of pale rock

    private float table(NovigenIslands.Site s, Place p) {
        int x = p.x, z = p.z;
        float k = s.scale;
        float top = (24.0f + 34.0f * Math.min(1.1f, k)) * s.tall * Math.min(1.0f, 0.42f + k * 0.75f) * (0.86f + 0.28f * unit(x / 260.0f + s.own, z / 260.0f));
        // how far back from the water the wall stands, and its flutes: upright ribs, for they do not know the height
        float back = lerp((10.0f + 34.0f * unit(x / 120.0f - s.own, z / 120.0f)) * k, 1.0f, p.bold) + p.soft * 24.0f * k;
        float rib = 1.0f - Math.abs(noise(x / 7.4f + 31.0f, z / 7.4f)), rib2 = 1.0f - Math.abs(noise(x / 17.0f, z / 17.0f + 43.0f));
        float edge = p.shore - back - rib * rib * 3.4f - rib2 * rib2 * 5.0f + noise(x / 44.0f, z / 44.0f - s.own) * 7.0f * k + 3.0f;
        // clefts cut far into the table
        float cleft = 1.0f - Math.abs(noise(x / (60.0f + 70.0f * k) + s.own, z / (60.0f + 70.0f * k) + 5.0f));
        edge -= smooth(0.93f, 0.99f, cleft) * 26.0f * k;
        float wall = smooth(0.0f, 3.6f, edge);
        // the skirt of fallen rock at its foot, long since under trees
        float skirt = p.strand + smooth(p.beach * 0.5f, Math.max(p.beach + 4.0f, back), p.shore) * Math.min(top * 0.34f, back * 0.55f) * (0.75f + 0.5f * unit(x / 50.0f, z / 50.0f - 7.0f)) + swell(x, z) * 0.4f;
        // the top: level, with a second step on wide ones
        float upper = smooth(0.0f, 4.0f, edge - (54.0f + 40.0f * unit(x / 140.0f, z / 140.0f + s.own)) * k - rib2 * 4.0f) * (7.0f + 9.0f * unit(x / 200.0f + 3.0f, z / 200.0f)) * Math.min(1.0f, k);
        float crown = top + upper + noise(x / 62.0f + 9.0f, z / 62.0f) * 1.8f + noise(x / 27.0f, z / 27.0f) * 0.7f - 1.6f * (1.0f - smooth(3.0f, 14.0f, edge)) * rib;
        if (edge > 0.0f && wall < 0.97f) p.stone = 1.0f;
        return lerp(skirt, Math.max(skirt, crown), wall);
    }

    // ------------------------------------------------------------------ grass terraces behind a cliff

    private float terraces(NovigenIslands.Site s, Place p) {
        int x = p.x, z = p.z;
        float k = s.scale;
        float cliff = (9.0f + 13.0f * unit(x / 130.0f + s.own, z / 130.0f)) * Math.min(1.0f, 0.35f + k) * s.tall;
        float back = lerp(9.0f + 12.0f * k, 0.6f, p.bold) + p.soft * 22.0f * k;
        float notch = 1.0f - Math.abs(noise(x / 33.0f + 7.0f, z / 33.0f - 3.0f));
        float edge = p.shore - back - chip(x, z) * 1.5f - smooth(0.88f, 0.98f, notch) * 9.0f * k;
        // the land climbs to the heart of the island ...
        float in = Math.max(0.0f, p.broad - 6.0f);
        float land = cliff + rise(in, 0.24f * s.radius) * (17.0f + 34.0f * unit(x / (190.0f * k + 60.0f) - 11.0f, z / (190.0f * k + 60.0f) + s.own)) * Math.min(1.0f, 0.2f + k * 0.85f) * s.tall
                + noise(x / 52.0f + 3.0f, z / 52.0f) * 3.0f * smooth(4.0f, 30.0f, in);
        // ... in steps, their edges bent like the lines of a map
        float high = 4.4f + 2.6f * unit(x / 240.0f, z / 240.0f - 9.0f);
        float at = (land + noise(x / 15.0f, z / 15.0f + 31.0f) * 0.9f + noise(x / 6.0f, z / 6.0f) * 0.35f) / high, base = (float) Math.floor(at), step = at - base;
        float tread = (base + smooth(0.70f, 0.90f, step)) * high + step * 1.1f;
        float wall = smooth(0.0f, 2.6f, edge);
        float h = lerp(p.strand + Math.min(5.0f, Math.max(0.0f, p.shore - p.beach) * 0.3f), Math.max(p.strand, tread), wall);
        if (wall < 0.97f && edge > 0.0f || step > 0.68f && step < 0.92f && notch > 0.35f) p.stone = 1.0f;
        // knolls of bare rock
        float knoll = needles(s, x, z, 41.0f, 4.0f, 7.0f, 4.0f, 13.0f, 0.42f, 3) * smooth(6.0f, 16.0f, edge) * Math.min(1.0f, 0.4f + k);
        if (knoll > 1.6f) p.stone = 1.0f;
        return h + Math.min(knoll, 5.0f + knoll * 0.45f);
    }

    // ------------------------------------------------------------------ red mesas between dunes

    private float mesas(NovigenIslands.Site s, Place p) {
        int x = p.x, z = p.z;
        float k = s.scale, in = Math.max(0.0f, p.shore - p.beach);
        // the sand: the dunes of the deserts, lower towards the water
        float low = p.strand + rise(in, 60.0f) * 4.5f;
        float dune = NovigenTerrain.duneHeight(this.n, x, z, 0, 8.0f, 1.0f);
        float h = lerp(low, Math.max(low, dune * (0.55f + 0.45f * Math.min(1.0f, k))), smooth(4.0f, 60.0f, in));
        // the mesas: where a slow noise is high, with walls in three beds, each a little farther back
        float wave = noise(x / (120.0f + 130.0f * k) + s.own, z / (120.0f + 130.0f * k) - 3.0f) + 0.38f * noise(x / 74.0f - 5.0f, z / 74.0f + s.own) + 0.10f * noise(x / 21.0f, z / 21.0f + 13.0f);
        float rib = 1.0f - Math.abs(noise(x / 9.0f + 3.0f, z / 9.0f));
        float edge = (wave - 0.10f) * 105.0f * (0.45f + 0.55f * k) - rib * rib * 3.5f - 20.0f * (1.0f - smooth(p.beach * 0.6f, p.beach + 26.0f * k, p.shore)) * (1.0f - p.bold) - p.soft * 60.0f;
        // at the water the walls stand back in beds and ribs as well, not cut off along the shore
        edge = Math.min(edge, p.shore * 0.8f - rib * rib * 5.0f - 6.0f * unit(x / 19.0f + 5.0f, z / 19.0f) + 2.0f);
        if (edge > -14.0f) {
            float top = (27.0f + 27.0f * unit(x / 310.0f - s.own, z / 310.0f)) * s.tall * Math.min(1.0f, 0.42f + k * 0.75f);
            float up = 0.36f * smooth(0.0f, 2.2f, edge) + 0.34f * smooth(6.0f, 8.4f, edge - 3.0f * unit(x / 25.0f, z / 25.0f)) + 0.30f * smooth(15.0f, 18.0f, edge - 7.0f * unit(x / 41.0f, z / 41.0f + 7.0f));
            float foot = 0.10f * smooth(-14.0f, 0.0f, edge);
            float raised = top * (foot + 0.92f * up) + (up > 0.99f ? swell(x, z) * 0.5f : 0.0f);
            h = lerp(h, Math.max(h * 0.4f, 4.0f), smooth(-14.0f, 4.0f, edge)) + raised;
            if (edge > 0.0f && edge < 27.0f && up < 0.985f) p.stone = 1.0f;
            p.mesa = edge > 0.0f;
        }
        return h;
    }

    // ------------------------------------------------------------------ a headland with a stepped rim

    private float stepped(NovigenIslands.Site s, Place p) {
        int x = p.x, z = p.z;
        float k = s.scale;
        float back = lerp((7.0f + 17.0f * unit(x / 100.0f, z / 100.0f + s.own)) * k, 0.4f, p.bold) + p.soft * 20.0f * k;
        float edge = p.shore - back - chip(x, z) * 1.2f + noise(x / 31.0f + 3.0f, z / 31.0f) * 3.0f;
        int steps = k < 0.45f ? 2 : 3 + (int) (part(s.hash, 1) * 2.99f);
        float h = p.strand, wide = 4.5f + 4.0f * unit(x / 60.0f - 3.0f, z / 60.0f), at = edge;
        for (int i = 0; i < steps; i++) {
            float up = (4.2f + 3.8f * unit(x / 85.0f + i * 17.0f, z / 85.0f - i * 5.0f)) * Math.min(1.0f, 0.5f + 0.6f * k) * s.tall;
            float step = smooth(0.0f, 1.9f, at);
            h += up * step;
            if (step > 0.0f && step < 0.97f || at > -0.5f && at < 2.6f) p.stone = 1.0f;
            // the ledges change their width along the coast and close up in places
            at -= wide * Math.max(0.35f, 1.0f + 0.9f * noise(x / 37.0f + i * 23.0f, z / 37.0f + 5.0f)) + (i == 0 ? 1.5f : 0.0f);
        }
        float in = Math.max(0.0f, at);
        return h + 0.6f * heart(s, x, z, p.broad) + rise(in, 70.0f * k) * (7.0f + 13.0f * unit(x / 130.0f + s.own, z / 130.0f + 3.0f)) * Math.min(1.0f, k) + swell(x, z) * smooth(2.0f, 24.0f, in);
    }

    // ------------------------------------------------------------------ soft hills behind long beaches

    private float hills(NovigenIslands.Site s, Place p) {
        int x = p.x, z = p.z;
        float k = s.scale, in = Math.max(0.0f, p.shore - p.beach);
        float wall = p.bold * smooth(0.6f, 3.6f, p.shore + chip(x, z)) * 7.0f * Math.min(1.0f, 0.4f + k);
        if (wall > 3.0f && p.shore < 5.0f) p.stone = 1.0f;
        // a line of low dunes right behind the sand
        float bank = smooth(0.0f, 7.0f, in) * (1.0f - smooth(12.0f, 30.0f, in)) * (1.0f - p.bold) * 2.6f * unit(x / 34.0f, z / 34.0f + 21.0f);
        float round = unit(x / (110.0f * k + 50.0f) + s.own, z / (110.0f * k + 50.0f));
        return p.strand + wall + bank + rise(p.broad, 75.0f * k + 12.0f) * round * round * 30.0f * Math.min(1.0f, 0.25f + k) * s.tall + heart(s, x, z, p.broad) + rise(in, 40.0f) * 2.5f + swell(x, z) * smooth(8.0f, 50.0f, in);
    }

    // ------------------------------------------------------------------ in the sea

    /** The rock that stands in the water before a cliff: its height over the sea floor. */
    float stack(NovigenIslands.Site s, int x, int z) {
        return needles(s, x, z, 37.0f, 3.2f, 4.5f, 13.0f, 30.0f, 0.34f, 4);
    }

    // ------------------------------------------------------------------ parts

    private float noise(float x, float z) {
        return this.n.noise2(x, z);
    }

    /** A noise from 0 to 1. */
    private float unit(float x, float z) {
        return Math.max(0.0f, Math.min(1.0f, this.n.noise2(x, z) * 0.6f + 0.5f));
    }

    /** What the weather broke out of a cliff's edge. */
    private float chip(int x, int z) {
        return noise(x / 11.0f - 5.0f, z / 11.0f + 23.0f) * 1.6f + noise(x / 4.3f + 9.0f, z / 4.3f) * 0.7f;
    }

    /** The high ground in the middle of a great island: long ridges with valleys between them, up to some 30 blocks; none on the smaller ones. */
    private float heart(NovigenIslands.Site s, int x, int z, float broad) {
        if (s.radius < 260.0f) return 0.0f;
        float bx = x + 40.0f * noise(x / 120.0f + 3.0f, z / 120.0f), bz = z + 40.0f * noise(x / 120.0f, z / 120.0f - 13.0f);
        float ridge = 1.0f - Math.abs(noise(bx / 210.0f - s.own, bz / 210.0f)), low = 1.0f - Math.abs(noise(bx / 84.0f, bz / 84.0f + s.own));
        return smooth(260.0f, 460.0f, s.radius) * smooth(30.0f, 170.0f, broad) * (ridge * ridge * 26.0f + low * low * 7.0f) * s.tall;
    }

    private float swell(int x, int z) {
        return noise(x / 46.0f + 23.0f, z / 46.0f - 5.0f) * 2.2f + noise(x / 21.0f - 3.0f, z / 21.0f + 37.0f) * 0.7f;
    }

    /** 0 at the shore, near 1 past twice {@code over} blocks. */
    private static float rise(float in, float over) {
        float t = in / over;
        return t * t / (0.35f + t * t);
    }

    private static long hash(long own, int i, int j) {
        long h = own ^ (i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        return h ^ h >>> 33;
    }

    /** One of six numbers from 0 to 1 in a hash. */
    private static float part(long h, int i) {
        return (h >>> 4 + i * 10 & 0x3FF) / 1024.0f;
    }

    private static float dist(float x, float z) {
        return (float) Math.sqrt(x * x + z * z);
    }

    private static float smooth(float edge0, float edge1, float v) {
        return NovigenTerrain.smooth(edge0, edge1, v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
