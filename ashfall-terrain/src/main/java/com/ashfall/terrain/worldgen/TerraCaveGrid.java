package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Where the big cave systems of one kind lie ({@link TerraIceSystem}: the glacier caves of {@link TerraIceCaverns} and the vibrant caverns of {@link TerraVibrantCaverns}): at most
 * one in each cell of a grid. Every system is a pure function of the seed and its cell, and is kept per world seed.
 */
final class TerraCaveGrid {
    static final int CELL = 224;
    private static final int TRIES = 6;
    /** how far the middle of a system may lie from the middle of its cell */
    private static final int JITTER = 36;
    private static final Object NOTHING = new Object();

    private final int share, salt;
    private final float openShare;
    private final Function<TerraBiomeSource, TerraIceSystem.Land> land;
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Object>> systems = new ConcurrentHashMap<>();

    /**
     * @param share     share of the cells (in percent) that try to hold a system; land that does not fit, is too low or too uneven holds none
     * @param openShare share of the systems that look for a place to open at the surface
     * @param salt      a number of its own for each kind
     */
    TerraCaveGrid(int share, float openShare, int salt, Function<TerraBiomeSource, TerraIceSystem.Land> land) {
        this.share = share;
        this.openShare = openShare;
        this.salt = salt;
        this.land = land;
    }

    /** The system of a grid cell, or null. */
    TerraIceSystem systemOf(TerraBiomeSource biomes, int gx, int gz) {
        long seed = biomes.seedValue();
        ConcurrentHashMap<Long, Object> cache = this.systems.get(seed);
        if (cache == null) {
            if (this.systems.size() > 3) this.systems.clear();
            cache = this.systems.computeIfAbsent(seed, k -> new ConcurrentHashMap<>());
        }
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) gx << 32) ^ (gz & 0xFFFFFFFFL));
        Object v = cache.get(key);
        if (v == null) {
            TerraIceSystem s = build(biomes, seed, gx, gz);
            v = s == null ? NOTHING : s;
            if (cache.size() > 20000) cache.clear();
            cache.put(key, v);
        }
        return v == NOTHING ? null : (TerraIceSystem) v;
    }

    private TerraIceSystem build(TerraBiomeSource biomes, long seed, int gx, int gz) {
        long h = TerraIceSystem.hash(seed, gx, gz, this.salt);
        if (Math.floorMod(h, 100L) >= this.share) return null;
        int cx = gx * CELL + CELL / 2 + Math.round((TerraIceSystem.unit(h, 40) * 2f - 1f) * JITTER);
        int cz = gz * CELL + CELL / 2 + Math.round((TerraIceSystem.unit(h, 41) * 2f - 1f) * JITTER);
        TerraIceSystem.Land ground = this.land.apply(biomes);
        // where the first way does not fit under the land, or its shaft finds no even, snowy ground to open on, others are tried
        boolean mayOpen = TerraIceSystem.unit(h, 42) < this.openShare;
        TerraIceSystem closed = null;
        for (int i = 0; i < TRIES; i++) {
            TerraIceSystem s = TerraIceSystem.layOut(ground, i == 0 ? h : TerraIceSystem.hash(h, i, 0, 2), cx, cz, mayOpen);
            if (s != null && s.open == mayOpen) return s;
            if (closed == null) closed = s;
        }
        return closed;
    }

    /** The systems of the nine cells around one cell, without the empty ones. */
    private record Neighbourhood(long seed, int gx, int gz, TerraIceSystem[] systems) {}

    /** the last ones asked for, shared by all threads: a chunk asks thousands of times for the same */
    private final java.util.concurrent.atomic.AtomicReferenceArray<Neighbourhood> last = new java.util.concurrent.atomic.AtomicReferenceArray<>(16);

    private TerraIceSystem[] systemsAround(TerraBiomeSource biomes, int gx, int gz) {
        int slot = (gx & 3) << 2 | gz & 3;
        Neighbourhood known = this.last.get(slot);
        long seed = biomes.seedValue();
        if (known != null && known.gx == gx && known.gz == gz && known.seed == seed) return known.systems;
        List<TerraIceSystem> found = new ArrayList<>(9);
        for (int x = gx - 1; x <= gx + 1; x++) {
            for (int z = gz - 1; z <= gz + 1; z++) {
                TerraIceSystem s = systemOf(biomes, x, z);
                if (s != null) found.add(s);
            }
        }
        TerraIceSystem[] systems = found.toArray(TerraIceSystem[]::new);
        this.last.set(slot, new Neighbourhood(seed, gx, gz, systems));
        return systems;
    }

    /** What is asked of the systems around a column, the first yes wins. */
    interface Question<T> {
        T ask(TerraIceSystem system);
    }

    /** The first answer that is not null of the systems of the nine cells around a column (a system reaches into the next cell at most), or null. */
    <T> T around(TerraBiomeSource biomes, int x, int z, Question<T> question) {
        for (TerraIceSystem s : systemsAround(biomes, Math.floorDiv(x, CELL), Math.floorDiv(z, CELL))) {
            T answer = question.ask(s);
            if (answer != null) return answer;
        }
        return null;
    }
}
