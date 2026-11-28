package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * Tectonic cave rules (MIT, Apollounknowndev) are ported here: the {@code cave_layer} term that stacks the cheese caverns into flat
 * horizontal layers, the thinner and longer noodle ridges, the depth cutoff that closes the caves under the surface, and the lava
 * tunnels along the deep floor (tectonic:lava_tunnel/ridges). The noise values are reimplemented on this mod's noise generator, not copied,
 * so the shapes follow the same idea but are not block-for-block the same as Tectonic. See docs/novigen-tectonic-credits.md.
 *
 * <p>Caves and Cliffs style underground, as a pure function of the position (no Minecraft classes, so SeedGen, the real chunks and the tests
 * share exactly one rule set): cheese caverns, spaghetti tunnels, noodle tunnels, stone pillars in the caverns, surface cave entrances
 * and aquifer fluids (dry caves, lava deep down, only occasional flooded cells).
 *
 * <p>The shapes follow vanilla's overworld noise router (1.18+): cheese is a 3D noise squashed on y (y/1.5) that carves where it is low,
 * spaghetti is the crossing of two 3D noise zero surfaces whose thickness and rarity are modulated by two more noises, noodles are the
 * same with thinner, more common tubes, and entrances are spaghetti tubes that are allowed up to the surface where an entrance noise
 * is low (the entrance noise gets more permissive towards the surface, like vanilla's {@code clamp((y+10)/40, -0.3, 0.3)} term).
 *
 * <p>On top of that come three Tectonic-style rules (ported from the density functions of Tectonic by Apollo, MIT licence, see
 * {@code licenses/TECTONIC-MIT.txt}): caves fade in with depth under the surface following Tectonic's smooth {@code cave/depth_cutoff}
 * spline instead of a hard roof, flat layered caverns ({@code tectonic:caves}: {@code 4*cave_layer^2 + clamp(0.27 + cave_cheese) +
 * clamp(1.5 - 0.64*sloped_cheese)} below zero), and winding lava tunnels near the bottom of the world
 * ({@code tectonic:lava_tunnel/total}: a ridged 2D noise tunnel that exists between 6 and 24 blocks above the world floor).
 */
public final class NovigenCaveField {
    /** Result of {@link #fluidAt}. */
    public static final int AIR = 0, WATER = 1, LAVA = 2;

    /** Vanilla's lava aquifer level: below this the deep caves hold lava lakes. */
    public static final int LAVA_LEVEL = -54;
    /** Caves never reach closer than this to the bedrock layer. */
    public static final int FLOOR_MARGIN = 8;
    /** Solid roof every non-entrance cave keeps under the surface. */
    public static final int ROOF = 8;
    /** Lava tunnels run in this band above the world floor (Tectonic: 6 to 24 blocks above the bottom; the lowest 2 are kept for bedrock). */
    public static final int LAVA_TUNNEL_TOP = 24;

    /** How deep under the surface an entrance reaches before it hands over to the normal cave network. */
    public static final int ENTRANCE_DEPTH = 34;

    /** Tectonic's {@code depth_cutoff}: 0 up to 13 blocks under the surface, 1 from 26 blocks on, smooth in between. */
    public static float depthCutoff(int depth) {
        float u = Math.max(0f, Math.min(1f, (depth - 13) / 13f));
        return u * u * (3f - 2f * u);
    }

    private final NoiseGenerator n;

    public NovigenCaveField(NoiseGenerator n) {
        this.n = n;
    }

    private float s(float x, float y, float z, float ox, float oy, float oz) {
        return n.noise3(x + ox, y + oy, z + oz);
    }

    /** Surface entrance noise at a column: low values open an entrance. Public so tests can count entrances. */
    public float entranceNoise(int x, int y, int z) {
        return s(x * 0.75f / 64f, y * 0.5f / 64f, z * 0.75f / 64f, 311.7f, 12.3f, -204.1f);
    }

    /** Vanilla's entrance threshold: the noise must be under this, and the threshold rises towards the surface. */
    private static float entranceThreshold(int y) {
        float g = Math.max(-0.3f, Math.min(0.3f, (y + 10) / 40f));
        return -0.38f + 0.12f * g; // about 5% of the near-surface volume, a bit more higher up
    }

    private float tube(int x, int y, int z, float scale, float oa, float ob, float rarityScale) {
        float a = s(x * scale, y * scale, z * scale, oa, 7.1f, -oa);
        float b = s(x * scale, y * scale, z * scale, ob, -33.3f, ob * 0.5f);
        return Math.max(Math.abs(a), Math.abs(b));
    }

    /**
     * True when the block is cave air. {@code surfaceY} is the solid ground height of the column (no water, no structure blend).
     * Entrances may reach the surface; every other cave keeps {@link #ROOF} blocks of roof.
     */
    public boolean isCave(int x, int y, int z, int surfaceY, int minY) {
        if (y < minY + FLOOR_MARGIN || y > surfaceY) return false;
        int depth = surfaceY - y;
        if (isLavaTunnel(x, y, z, minY)) return true;

        // ---- entrances: spaghetti tubes opened up towards the surface
        if (depth <= ENTRANCE_DEPTH) {
            float e = entranceNoise(x, y, z);
            float thr = entranceThreshold(y);
            if (e < thr) {
                // the further the entrance noise is under the threshold, the fatter the tube
                float fat = Math.min(0.12f, (thr - e) * 0.9f);
                float rarity = 0.4f;
                float t = 0.07f + fat;
                if (tube(x, y, z, 1f / 26f, 91.3f, -57.7f, rarity) < t) return true;
            }
        }
        if (depth < ROOF) return false;

        // roof taper: caves thin out in the last blocks under the roof
        // (Tectonic's depth_cutoff spline instead of a linear taper: caves fade in smoothly between 13 and 26 blocks under the surface)
        float taper = (1f - depthCutoff(depth)) * 0.22f;

        // ---- spaghetti 3D: two crossing noise zero surfaces; rarity and thickness are modulated
        float rarity = s(x / 220f, y / 220f, z / 220f, 500.5f, 40f, 17f);
        // big, rare tunnel systems: low-frequency tubes (wide), and only in about a third of the underground (a gate noise), so the
        // caves are no longer a dense net of small tunnels
        float gate = s(x / 240f, y / 160f, z / 240f, -61f, 28f, 404f);
        if (gate > -0.15f) {
            float sc = 1f / (rarity > 0.1f ? 44f : 32f);
            float thick = 0.045f + 0.055f * (s(x / 80f, y / 90f, z / 90f, -88f, 5f, 321f) * 0.5f + 0.5f);
            if (tube(x, y, z, sc, 17.9f, 130.2f, rarity) < thick - taper) return true;
        }

        // ---- cheese caverns: low values of a y-squashed 3D noise, bigger with depth, pillars left standing
        float cheese = s(x / 80f, y / 90f, z / 80f, -300f, 9f, 77f);
        float deep = Math.max(0f, Math.min(1f, (40 - y) / 100f)); // wider caverns lower down
        if (cheese < -0.46f - 0.05f * deep + taper * 2.0f) {
            float pillar = s(x / 24f, y / 60f, z / 24f, 40f, -9f, 810f);
            float pillarN = s(x / 70f, y / 70f, z / 70f, 12f, 66f, -400f);
            boolean pillarHere = pillar > 0.58f - 0.25f * Math.max(0f, pillarN) ;
            if (!pillarHere) return true;
        }

        // ---- Tectonic layered caverns: flat sheets of cheese cave stacked in y (cave_layer has a y scale of 8)
        {
            float layer = s(x / 190f, y / 30f, z / 190f, 150f, -71f, 9.5f);
            float chz = s(x / 110f, y / 74f, z / 110f, 61f, 5.5f, -33f);
            float sloped = 0.12f * depth; // stand-in for Tectonic's sloped_cheese: grows with depth under the surface
            float roofTerm = Math.max(0f, Math.min(0.5f, 1.5f - 0.64f * sloped));
            float v = 4f * layer * layer + Math.max(-1f, Math.min(1f, 0.46f + chz)) + roofTerm;
            if (v < 0f && depth >= ROOF + 6) {
                float pillar = s(x / 14f, y / 60f, z / 14f, 40f, -9f, 810f);
                if (pillar < 0.6f) return true;
            }
        }

        // ---- noodles: thin, common tubes, only where the noodle toggle noise is positive
        if (y > minY + 30 && depth > ROOF + 4) {
            float toggle = s(x / 80f, y / 80f, z / 80f, 7.7f, 61f, -122f);
            if (toggle > 0.15f) {
                float nt = 0.03f + 0.03f * (s(x / 60f, y / 60f, z / 60f, 202f, 3f, 99f) * 0.5f + 0.5f);
                // Tectonic noodle ridges: both ridge noises at 2.667x the base noise, about 1/48 per block
                if (tube(x, y, z, 1f / 52f, 211.1f, -145.3f, 0f) < nt - taper * 0.5f) return true;
            }
        }
        return false;
    }

    /**
     * Tectonic's lava tunnels ({@code tectonic:lava_tunnel/total}): a ridged 2D noise ({@code 8*|ridge noise|} with domain shifts of 24 blocks)
     * is negative along thin winding bands, and carves a tunnel between 6 and 24 blocks above the world floor, widest around 12 above it.
     * It is a function of x/z and the height above the floor only, so the tunnels are vertical-walled snake channels. The lava that
     * fills them below {@link #LAVA_LEVEL} comes from {@link #fluidAt}.
     */
    public boolean isLavaTunnel(int x, int y, int z, int minY) {
        int a = y - minY; // Tectonic's above_bottom_y
        if (a <= 6 || a >= 24) return false;
        float w;
        if (a <= 12) { float u = (a - 6) / 6f; w = u * u * (3f - 2f * u); }
        else if (a <= 18) { float u = (a - 12) / 6f; w = 1f - 0.8f * (u * u * (3f - 2f * u)); }
        else { float u = (a - 18) / 6f; w = 0.2f * (1f - u * u * (3f - 2f * u)); }
        float off = n.noise2(x / 256f + 13.7f, z / 256f - 41.9f);
        float off4 = n.noise2(x / 64f - 7.3f, z / 64f + 88.1f);
        float shiftX = 24f * n.noise2(x / 16f + 3.3f, z / 16f + 71.7f);
        float shiftZ = 24f * n.noise2(x / 16f - 29.1f, z / 16f + 5.9f);
        float ridgeN = n.noise2((x + shiftX) / 128f + 500f, (z + shiftZ) / 128f - 250f);
        // floor term: 0.5 at 4 above the world floor, 0 from 16 on
        float floorSpline = a >= 16 ? 0f : Math.min(0.5f, 0.5f - 0.044f * (a - 4));
        float ridges = -0.3f + 0.5f * off + floorSpline * (0.8f + off4) + 8f * Math.abs(ridgeN);
        return w * ridges < -0.004f;
    }

    /**
     * What fills a cave block. The fluid depends only on the column (never on a y cell), so a fluid always fills a cave from its floor up to a
     * level and can never float over air: below {@link #LAVA_LEVEL} lava fills the cave floors in wide lava fields (a 2D noise), and above it
     * about one 48x48 area in eight is flooded up to a waterline (between y=-50 and y=40) that is the same over the whole area. Everything else
     * stays dry, so inland caves are never flooded to the sea level.
     */
    public int fluidAt(int x, int y, int z, long seed) {
        int cx = Math.floorDiv(x, 48);
        int cz = Math.floorDiv(z, 48);
        long h = seed ^ ((long) cx * 341873128712L) ^ ((long) cz * 132897987541L);
        h *= 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        if (Math.floorMod(h, 8L) == 0L) {
            int level = -50 + (int) (((h * 0xBF58476D1CE4E5B9L) >>> 33) % 91L);
            return y <= level ? WATER : AIR; // flooded all the way down to the cave floor, even below the lava level
        }
        if (y <= LAVA_LEVEL) {
            float l = s(x / 46f, 0.5f, z / 46f, -910f, 3f, 14f);
            return l > 0.12f ? LAVA : AIR;
        }
        return AIR;
    }
}
