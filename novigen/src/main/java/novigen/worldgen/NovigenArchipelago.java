package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * Mega archipelago continents: the continents of the continental world type are broken up into islands, like a drowned hilly landscape
 * (the Stockholm and Turku archipelagos, Lofoten). Every continent is one of two types, picked by a slow regional noise (so a continent is
 * mostly one type, and two merged continents fade from one type into the other instead of switching at a line):
 * <ul>
 * <li><b>Normal</b>: a broad archipelago belt around a mainland heart. In the outer 700 to 1300 blocks of the continent long winding sounds
 * (straits 40 to 200 blocks wide) split the land into big islands; toward the outer edge the sounds widen, a second, finer network cuts the
 * land into smaller islands, and islets and skerries lie off the coast. Inland the sounds end in fading valleys, and the mainland heart is
 * far enough from any water for the mountains to rise to their full height, gradually, as everywhere else.</li>
 * <li><b>Sparse</b>: a cluster of small and medium islands lying close together, with narrow shallow channels between them, so the
 * continent is a landmass of islands that are not connected. Islands are bigger and closer in the middle of the cluster and smaller and
 * further apart toward its edge, and the cluster reaches a little (up to 130 blocks) beyond the continent's own coast.</li>
 * </ul>
 *
 * <p>The result is a signed distance from the shore in blocks (positive on land), the same unit as the continent coast it replaces, so the
 * beach, the sea floor, the mountain fade and the biome layer keep working unchanged. Shapes come from noise thresholds whose value is
 * turned into blocks by the noise's slope at its zero crossings, so there is no gradient to estimate and the field is continuous. Pure
 * function of (noise, continent coast, x, z), shared by the chunk generator, the biome source, SeedGen and the GPU kernel
 * ({@code nov_archipelago_coast} in {@code terrain_parts.cl}, ported line for line; keep them identical).
 */
public final class NovigenArchipelago {

    private NovigenArchipelago() {}

    /** Slope of {@code noise2} at its zero crossings per unit of input (measured): a value v of noise2(x / L) is about v * L / G blocks from its zero line. */
    static final float G = 1.67f;
    /**
     * The farthest the islands of an archipelago reach out to sea from the continent's coast, in blocks. Two continents are at least
     * {@code ContinentalNoise.MIN_CONTINENT_GAP} apart, which leaves at least 1500 blocks of open sea between their outermost islands.
     */
    static final float OUTER_REACH = 130.0f;
    /** Below this continent coast distance (far out at sea) neither type changes anything: the result is the continent coast itself. */
    static final float REACH = -600.0f;

    /** Seam-free blend of the two types: 0 = Normal, 1 = Sparse. {@code share} is the fraction of continents that are Sparse. */
    public static float sparseWeight(NoiseGenerator n, int wx, int wz, float share) {
        if (share <= 0.0f) return 0.0f;
        if (share >= 1.0f) return 1.0f;
        float q = shareThreshold(share);
        return NovigenTerrain.smooth(q - 0.12f, q + 0.12f, typeNoise(n, wx, wz));
    }

    /**
     * The slow regional noise that picks the type (Sparse where it is high). Its scale goes with the size of the continents (about 10,000 blocks
     * across): a much shorter one puts Sparse patches into the middle of a continent, whose channels then cut into its mountains.
     */
    static float typeNoise(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 6800.0f + 517.0f, wz / 6800.0f - 233.0f);
    }

    private static final class Threshold {
        final float share;
        final float q;

        Threshold(float share) {
            this.share = share;
            // logistic approximation of the inverse normal distribution (good to about 0.01 between 5 and 95 percent); noise2 is close to
            // normal with a standard deviation of 0.41
            float p = Math.max(0.02f, Math.min(0.98f, share));
            this.q = (float) (0.41 * 0.5875 * Math.log((1.0 - p) / p));
        }
    }

    private static volatile Threshold threshold = new Threshold(0.4f);

    /** Noise level that {@code share} of the map lies above (the GPU kernel gets it as {@code NOV_SPARSE_Q}). */
    public static float shareThreshold(float share) {
        Threshold t = threshold;
        if (t.share != share) threshold = t = new Threshold(share);
        return t.q;
    }

    /** Signed shore distance (blocks, positive on land) of the archipelago built on a continent whose own coast distance is {@code ac}. */
    public static float coast(NoiseGenerator n, float ac, int wx, int wz, float share) {
        if (ac < REACH) return ac;
        float t = 0.0f;
        float typeEdge = Float.MAX_VALUE; // blocks from the nearest Sparse area (where the blend toward it starts), for the Normal mainland heart
        if (share >= 1.0f) {
            t = 1.0f;
        } else if (share > 0.0f) {
            float q = shareThreshold(share);
            float s = typeNoise(n, wx, wz);
            t = NovigenTerrain.smooth(q - 0.12f, q + 0.12f, s);
            typeEdge = (q - 0.12f - s) * (6800.0f / G);
        }
        float normal = t < 1.0f ? normalCoast(n, ac, typeEdge, wx, wz) : 0.0f;
        float sparse = t > 0.0f ? sparseCoast(n, ac, wx, wz) : 0.0f;
        return normal + (sparse - normal) * t;
    }

    static float smax(float a, float b, float k) {
        return -NovigenTerrain.smin(-a, -b, k);
    }

    /** Distance in blocks to the centre line of a winding sound: the zero line of domain-warped noise of scale {@code lam}. */
    static float sound(NoiseGenerator n, int wx, int wz, float lam, float warpLam, float warpAmp, float salt) {
        float fine = warpLam * 0.37f;
        float fx = wx + n.noise2(wx / warpLam + salt, wz / warpLam - 71.0f) * warpAmp
                + n.noise2(wx / fine - 13.0f, wz / fine + salt) * (warpAmp * 0.35f);
        float fz = wz + n.noise2(wx / warpLam - 301.0f, wz / warpLam + salt) * warpAmp
                + n.noise2(wx / fine + salt, wz / fine + 59.0f) * (warpAmp * 0.35f);
        return Math.abs(n.noise2(fx / lam + 37.0f, fz / lam - salt)) * lam / G;
    }

    /** 0..1 noise of scale {@code lam}. */
    static float unit(NoiseGenerator n, int wx, int wz, float lam, float salt) {
        return n.noise2(wx / lam + salt, wz / lam - salt * 0.5f) * 0.5f + 0.5f;
    }

    /** Small, fast wobble of an island's shore (blocks). */
    static float fineRagged(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 21.0f + 811.0f, wz / 21.0f - 377.0f) * 3.0f + n.noise2(wx / 7.0f - 97.0f, wz / 7.0f + 613.0f) * 1.2f;
    }

    /** Drowned hills: three octaves of warped noise of scale {@code lam}, about -1..1. */
    static float hills(NoiseGenerator n, int wx, int wz, float lam, float third, float salt) {
        float wl = lam * 1.4f;
        float wa = lam * 0.55f;
        float fx = wx + n.noise2(wx / wl + salt, wz / wl + 191.0f) * wa;
        float fz = wz + n.noise2(wx / wl - 487.0f, wz / wl + salt) * wa;
        float l2 = lam * 0.4f;
        float l3 = lam * 0.16f;
        return (n.noise2(fx / lam - salt, fz / lam + 23.0f)
                + n.noise2(fx / l2 + 71.0f, fz / l2 - salt) * 0.4f
                + n.noise2(fx / l3 - 5.0f, fz / l3 + salt) * third) / 1.15f;
    }

    /** Normal type: big islands split by winding sounds around a mainland heart, breaking into smaller islands and skerries toward the outer edge. */
    static float normalCoast(NoiseGenerator n, float ac, float typeEdge, int wx, int wz) {
        float w1 = 22.0f + 70.0f * unit(n, wx, wz, 405.0f, 911.0f) + 0.30f * Math.max(0.0f, 450.0f - ac);
        float a = NovigenTerrain.smin(ac, sound(n, wx, wz, 1035.0f, 540.0f, 440.0f, 1201.0f) - w1, 25.0f);
        // The big sounds belong to the archipelago belt, the outer 700 to 1300 blocks of the continent. Deeper inland the field blends back to a
        // plain distance, so a sound ends in a fading valley and the continent keeps a mainland heart far enough from any water for the mountains
        // to rise to their full height (on islands alone the gradual build-up from the shore caps them far lower). That distance is the one to the
        // continent's coast or to the nearest Sparse area, whichever is nearer (500 blocks are added to the latter for the islands' channels
        // starting further in than the type blend does), so the heart never borders a cluster of islands either.
        float heart = Math.min(ac, typeEdge + 500.0f);
        float core = NovigenTerrain.smooth(700.0f, 1300.0f, heart);
        if (core > 0.0f) a += (heart - a) * core;
        float z2 = NovigenTerrain.smooth(800.0f, 300.0f, ac);
        if (z2 > 0.0f) {
            // The finer sounds belong to the outer part only: from 300 to 800 blocks inland the field blends back to the one without them, so a
            // sound narrows to its end and goes on as a fading lowland line. Blending the result (not pushing the sound away with a big offset)
            // keeps the shore distance as smooth as a plain coast, so the mountain fade, which follows it, has no sudden ramp.
            float w2 = 10.0f + 30.0f * unit(n, wx, wz, 225.0f, 1733.0f);
            float fine = NovigenTerrain.smin(a, sound(n, wx, wz, 383.0f, 270.0f, 207.0f, 2459.0f) - w2, 25.0f);
            a += (fine - a) * z2;
        }
        // An islet stands at most (1.22 - 0.36) * 54.2 + 4.2 = 51 blocks high, and smax only rounds within k = 10 of the higher value, so above
        // 65 the islet field cannot change the result (an early exit at the islet maximum itself would leave a small step in the field).
        if (a > 65.0f) return a;
        // islets and skerries: peaks of a small drowned-hill field, off the coast and in the sounds, none farther out to sea than OUTER_REACH
        // (an islet needs the blend to be over about x / (45 + x) at x blocks off the coast, so none stands beyond about 120)
        float m = NovigenTerrain.smooth(-260.0f, -60.0f, ac);
        if (m <= 0.0f) return a;
        float lam = 95.0f;
        float tIslet = 0.36f + 0.25f * NovigenTerrain.smooth(-60.0f, -300.0f, ac);
        float islet = (hills(n, wx, wz, lam, 0.0f, 3371.0f) - tIslet) * lam / (G * 1.05f) + fineRagged(n, wx, wz);
        return a + (smax(a, islet, 10.0f) - a) * m;
    }

    /** Sparse type: small and medium islands close together, bigger and closer in the middle of the cluster. */
    static float sparseCoast(NoiseGenerator n, float ac, int wx, int wz) {
        float lam = 330.0f;
        float tIsland = 0.25f - 0.29f * NovigenTerrain.smooth(-200.0f, 1800.0f, ac);
        float island = (hills(n, wx, wz, lam, 0.04f, 4127.0f) - tIsland) * lam / (G * 1.05f);
        // narrow channels keep neighbouring islands apart, so the cluster stays a group of separate islands
        float split = sound(n, wx, wz, 212.0f, 171.0f, 127.0f, 5303.0f) - (10.0f + 14.0f * unit(n, wx, wz, 135.0f, 6151.0f));
        island = NovigenTerrain.smin(island, split, 12.0f) + fineRagged(n, wx, wz);
        float reach = OUTER_REACH * NovigenTerrain.smooth(-500.0f, -100.0f, ac);
        return NovigenTerrain.smin(ac + reach, island, 40.0f);
    }
}
