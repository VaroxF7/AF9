package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * Caves and Cliffs style underground, as a pure function of the position (no Minecraft classes, so SeedGen, the real chunks and the tests
 * share exactly one rule set): cheese caverns, spaghetti tunnels, noodle tunnels, stone pillars in the caverns, surface cave entrances
 * and aquifer fluids (dry caves, lava deep down, only occasional flooded cells).
 *
 * <p>The shapes follow vanilla's overworld noise router (1.18+): cheese is a 3D noise squashed on y (y/1.5) that carves where it is low,
 * spaghetti is the crossing of two 3D noise zero surfaces whose thickness and rarity are modulated by two more noises, noodles are the
 * same with thinner, more common tubes, and entrances are spaghetti tubes that are allowed up to the surface where an entrance noise
 * is low (the entrance noise gets more permissive towards the surface, like vanilla's {@code clamp((y+10)/40, -0.3, 0.3)} term).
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
    /** How deep under the surface an entrance reaches before it hands over to the normal cave network. */
    public static final int ENTRANCE_DEPTH = 34;

    private final NoiseGenerator n;

    public NovigenCaveField(NoiseGenerator n) {
        this.n = n;
    }

    private float s(float x, float y, float z, float ox, float oy, float oz) {
        return n.noise3(x + ox, y + oy, z + oz);
    }

    /** Surface entrance noise at a column: low values open an entrance. Public so tests can count entrances. */
    public float entranceNoise(int x, int y, int z) {
        return s(x * 0.75f / 56f, y * 0.5f / 56f, z * 0.75f / 56f, 311.7f, 12.3f, -204.1f);
    }

    /** Vanilla's entrance threshold: the noise must be under this, and the threshold rises towards the surface. */
    private static float entranceThreshold(int y) {
        float g = Math.max(-0.3f, Math.min(0.3f, (y + 10) / 40f));
        return -0.37f + 0.12f * g; // about 5% of the near-surface volume, a bit more higher up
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

        // ---- entrances: spaghetti tubes opened up towards the surface
        if (depth <= ENTRANCE_DEPTH) {
            float e = entranceNoise(x, y, z);
            float thr = entranceThreshold(y);
            if (e < thr) {
                // the further the entrance noise is under the threshold, the fatter the tube
                float fat = Math.min(0.12f, (thr - e) * 0.9f);
                float rarity = 0.4f;
                float t = 0.07f + fat;
                if (tube(x, y, z, 1f / 22f, 91.3f, -57.7f, rarity) < t) return true;
            }
        }
        if (depth < ROOF) return false;

        // roof taper: caves thin out in the last blocks under the roof
        float taper = depth >= ROOF + 10 ? 0f : (ROOF + 10 - depth) * 0.012f;

        // ---- spaghetti 3D: two crossing noise zero surfaces; rarity and thickness are modulated
        float rarity = s(x / 220f, y / 220f, z / 220f, 500.5f, 40f, 17f);
        float sc = 1f / (rarity > 0.1f ? 38f : 26f);
        float thick = 0.045f + 0.06f * (s(x / 70f, y / 70f, z / 70f, -88f, 5f, 321f) * 0.5f + 0.5f);
        if (tube(x, y, z, sc, 17.9f, 130.2f, rarity) < thick - taper) return true;

        // ---- cheese caverns: low values of a y-squashed 3D noise, bigger with depth, pillars left standing
        float cheese = s(x / 56f, y / 84f, z / 56f, -300f, 9f, 77f);
        float deep = Math.max(0f, Math.min(1f, (40 - y) / 100f)); // wider caverns lower down
        if (cheese < -0.5f - 0.05f * deep + taper * 2.0f) {
            float pillar = s(x / 14f, y / 60f, z / 14f, 40f, -9f, 810f);
            float pillarN = s(x / 70f, y / 70f, z / 70f, 12f, 66f, -400f);
            boolean pillarHere = pillar > 0.58f - 0.25f * Math.max(0f, pillarN) ;
            if (!pillarHere) return true;
        }

        // ---- noodles: thin, common tubes, only where the noodle toggle noise is positive
        if (y > minY + 30 && depth > ROOF + 4) {
            float toggle = s(x / 80f, y / 80f, z / 80f, 7.7f, 61f, -122f);
            if (toggle > 0.05f) {
                float nt = 0.02f + 0.02f * (s(x / 60f, y / 60f, z / 60f, 202f, 3f, 99f) * 0.5f + 0.5f);
                if (tube(x, y, z, 1f / 20f, 211.1f, -145.3f, 0f) < nt - taper * 0.5f) return true;
            }
        }
        return false;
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
