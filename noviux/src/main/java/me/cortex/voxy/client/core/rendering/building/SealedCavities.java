package me.cortex.voxy.client.core.rendering.building;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Finds the sealed cavities of a 32^3 section: groups of non-opaque cells (air, water, glass, leaves, ...) that are completely enclosed by fully
 * opaque cells inside the section and never touch the section border. Nothing outside the section can look into such a cavity, so no face that
 * only borders a sealed cavity can ever be seen, and the mesher can drop it. The picture does not change at all: a cavity that touches the
 * section border (every cave that continues into the next section, every cave mouth, the whole open sky) is never sealed, because whatever lies on
 * the other side of the border is treated as open. Only the section's own data is used, so no neighbour has to be re-meshed when something changes.
 *
 * Pure bit mask code on the mesher's row masks (index = y * 32 + z, bit = x), no Minecraft types.
 */
public final class SealedCavities {
    private SealedCavities() {}

    /** kill switch for comparing performance or finding a bug (-Dnoviux.sealedCavityCull=false) */
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("noviux.sealedCavityCull", "true"));

    /** more sweep pairs than this means a maze-like section, which is simply left alone (no culling, never a wrong picture) */
    private static final int MAX_SWEEPS = 48;

    private static final int BORDER_X = 1 | (1 << 31);

    //statistics for the periodic "voxy stats" line
    public static final AtomicLong MESHES = new AtomicLong();
    public static final AtomicLong MESHES_WITH_CAVITY = new AtomicLong();
    public static final AtomicLong CAVITY_CELLS = new AtomicLong();
    public static final AtomicLong HIDDEN_FACES = new AtomicLong();
    public static final AtomicLong GAVE_UP = new AtomicLong();

    public static String statsLine() {
        long m = MESHES.get();
        return "Sealed cavities: meshes=" + m + " withCavity=" + MESHES_WITH_CAVITY.get() + " cells=" + CAVITY_CELLS.get() + " hiddenFaces=" + HIDDEN_FACES.get() + " gaveUp=" + GAVE_UP.get();
    }

    /**
     * Computes the sealed cells. {@code opaque} holds one int per x row (index y*32+z, bit x) with the fully opaque cells. {@code sealed} receives the
     * sealed non-opaque cells in the same layout. Returns false if nothing is sealed (or the search was given up), in which case {@code sealed}
     * is all zero and must not be used.
     */
    public static boolean find(int[] opaque, int[] sealed) {
        final int[] open = sealed;//reused as the flood fill state, turned into the answer at the end
        boolean anyOpaque = false;
        boolean anyInterior = false;
        for (int idx = 0; idx < 1024; idx++) {
            int o = opaque[idx];
            if (o != 0) anyOpaque = true;
            int y = idx >> 5, z = idx & 31;
            boolean borderRow = y == 0 || y == 31 || z == 0 || z == 31;
            int t = ~o;
            if (!borderRow && (t & ~BORDER_X) != 0) anyInterior = true;
            open[idx] = borderRow ? t : (t & BORDER_X);
        }
        if (!anyOpaque || !anyInterior) {//nothing can be enclosed
            java.util.Arrays.fill(sealed, 0);
            return false;
        }

        int sweeps = 0;
        boolean changed = true;
        while (changed) {
            if (sweeps++ >= MAX_SWEEPS) {
                java.util.Arrays.fill(sealed, 0);
                GAVE_UP.incrementAndGet();
                return false;
            }
            changed = false;
            for (int idx = 33; idx < 1024 - 33; idx++) changed |= spread(opaque, open, idx);
            for (int idx = 1024 - 34; idx >= 33; idx--) changed |= spread(opaque, open, idx);
        }

        boolean any = false;
        for (int idx = 0; idx < 1024; idx++) {
            int s = ~opaque[idx] & ~open[idx];
            sealed[idx] = s;
            if (s != 0) any = true;
        }
        return any;
    }

    /** spreads the open state into one row from its +-y, +-z neighbours and along x; returns whether the row changed */
    private static boolean spread(int[] opaque, int[] open, int idx) {
        int z = idx & 31;
        if (z == 0 || z == 31) return false;//border rows are fully open already
        int t = ~opaque[idx];
        int old = open[idx];
        int o = old | (t & (open[idx - 32] | open[idx + 32] | open[idx - 1] | open[idx + 1]));
        while (true) {
            int n = o | (t & ((o << 1) | (o >>> 1)));
            if (n == o) break;
            o = n;
        }
        if (o == old) return false;
        open[idx] = o;
        return true;
    }

    /** number of faces between opaque cells and sealed cells (the faces the mesher no longer emits), for the statistics only */
    public static int countHiddenFaces(int[] opaque, int[] sealed) {
        int n = 0;
        for (int idx = 0; idx < 1024; idx++) {
            int s = sealed[idx];
            if (s == 0) continue;
            int y = idx >> 5, z = idx & 31;
            n += Integer.bitCount(s & (opaque[idx] << 1)) + Integer.bitCount(s & (opaque[idx] >>> 1));
            if (y > 0) n += Integer.bitCount(s & opaque[idx - 32]);
            if (y < 31) n += Integer.bitCount(s & opaque[idx + 32]);
            if (z > 0) n += Integer.bitCount(s & opaque[idx - 1]);
            if (z < 31) n += Integer.bitCount(s & opaque[idx + 1]);
        }
        return n;
    }
}
