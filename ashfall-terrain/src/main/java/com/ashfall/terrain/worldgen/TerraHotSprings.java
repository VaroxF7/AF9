package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.ashfall.terrain.TerraHotSpringBlocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Hot Springs ({@code ashfall_terrain:hot_springs}): warm lakes in the spruce forests at the foot of the mountains, ringed by mats of heat-loving microbes
 * in yellow, orange and rust, a dark band, white sinter and grey gravel, with wooded islands and spits between the bays, small bright pools in the
 * forest around them and geysers on the sinter. The look follows Janne's pictures of the biome of the same idea in Terralith (and Yellowstone, which
 * both have in mind); shapes, rules, blocks and code are Terra's own, nothing of Terralith is copied.
 *
 * <p>A spring is part of the terrain height and of the surface paint, not something set into a finished chunk: {@link #ground} gives the height with the
 * basin in it (every caller of {@link TerraBiomeSource#heightAt} sees it: trees, structures, snow, caves, SeedGen) and {@link #paint} lays the mats and
 * fills the water. Both are pure functions of the seed and the position.</p>
 *
 * <p>Water can not run out: a spring's water level lies one block under the lowest natural ground within its whole reach, and every column of the
 * reach that is not water is at least as high as the water. A basin is only ever cut into the land, never dammed up on it. No spring lies where a river
 * of {@link TerraRivers} or its cave under a mountain passes ({@link #riverNear}), so the river carver needs no exception for them.</p>
 */
public final class TerraHotSprings {

    public static final String ID = "ashfall_terrain:hot_springs";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(TerraColumns.biomeId(biome));
    }

    /** One lake at most per cell of this size, all of it inside its cell, so a column only ever asks its own cell. */
    static final int CELL = 288;
    /** The small pools and lone geysers: a sixth of {@link #CELL}, so such a cell lies in exactly one big one. */
    static final int SMALL_CELL = 48;
    /** The ground of a lake may differ by this much within its reach; steeper land takes a smaller lake or none. */
    private static final int LAKE_RELIEF = 26, SMALL_RELIEF = 4;
    /** Widths in blocks (times the spring's own scale): where the bare bands end, and how far past that the ground climbs back to the land. */
    private static final float BANDS = 11.5f, CLIMB = 14.0f;
    private static final int[] LAKE_RADII = {112, 94, 78, 62, 48, 36};
    /** Rock that stays whole under a spring's bed and shore, so that no cave drains it. */
    static final int ROOF = 14;

    enum Kind { LAKE, POOL, GEYSER }

    /** A geyser: a low cone of sinter with the vent on its top. */
    record Vent(int x, int z, float height) {}

    /** One spring. No water lies farther than {@code r} from the centre, nothing of it farther than {@code reach}. {@code scale} is the width of its bands. */
    record Spring(Kind kind, int x, int z, float r, float scale, int water, int deepest, float off, List<Vent> vents) {
        float reach() {
            return r + (BANDS + CLIMB) * scale;
        }

        boolean reaches(int wx, int wz) {
            float dx = wx - x, dz = wz - z, reach = reach();
            return dx * dx + dz * dz < reach * reach;
        }
    }

    private static final Spring NONE = new Spring(Kind.POOL, 0, 0, 0, 0, 0, 0, 0, List.of());

    private final TerraBiomeSource biomes;
    private final NoiseGenerator noise;
    private final long seed;
    private final ConcurrentHashMap<Long, Spring> lakes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Spring> small = new ConcurrentHashMap<>();

    TerraHotSprings(TerraBiomeSource biomes, NoiseGenerator noise, long seed) {
        this.biomes = biomes;
        this.noise = noise;
        this.seed = seed;
    }

    // ------------------------------------------------------------------------------------------------------------ layout

    private static long key(int cx, int cz) {
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        return it.unimi.dsi.fastutil.HashCommon.mix(((long) cx << 32) | (cz & 0xFFFFFFFFL));
    }

    private SplittableRandom random(int cx, int cz, long salt) {
        return new SplittableRandom((seed ^ salt) * 0x9E3779B97F4A7C15L + cx * 341873128712L + cz * 132897987541L);
    }

    /** The spring whose reach holds the column, or null. */
    Spring at(int wx, int wz, int seaLevel) {
        Spring lake = lake(Math.floorDiv(wx, CELL), Math.floorDiv(wz, CELL), seaLevel);
        if (lake != null && lake.reaches(wx, wz)) return lake;
        Spring pool = small(Math.floorDiv(wx, SMALL_CELL), Math.floorDiv(wz, SMALL_CELL), seaLevel);
        return pool != null && pool.reaches(wx, wz) ? pool : null;
    }

    /** Whether any spring reaches into an area. */
    boolean reachInto(int x0, int z0, int width, int depth, int seaLevel) {
        for (int x = x0; x < x0 + width; x++) {
            for (int z = z0; z < z0 + depth; z++) {
                if (at(x, z, seaLevel) != null) return true;
            }
        }
        return false;
    }

    // Two threads that ask for a cell at once both work it out and store the same answer.
    Spring lake(int cx, int cz, int seaLevel) {
        long key = key(cx, cz);
        Spring s = lakes.get(key);
        if (s == null) {
            s = makeLake(cx, cz, seaLevel);
            if (s == null) s = NONE;
            if (lakes.size() > 50_000) lakes.clear();
            lakes.put(key, s);
        }
        return s == NONE ? null : s;
    }

    Spring small(int cx, int cz, int seaLevel) {
        long key = key(cx, cz);
        Spring s = small.get(key);
        if (s == null) {
            s = makeSmall(cx, cz, seaLevel);
            if (s == null) s = NONE;
            if (small.size() > 200_000) small.clear();
            small.put(key, s);
        }
        return s == NONE ? null : s;
    }

    private Spring makeLake(int cx, int cz, int seaLevel) {
        SplittableRandom rand = random(cx, cz, 0x5B12L);
        for (int radius : LAKE_RADII) {
            int room = (int) Math.floor(CELL / 2.0 - (radius + BANDS + CLIMB)) - 1;
            for (int attempt = 0; attempt < 16; attempt++) {
                int x = cx * CELL + CELL / 2 + rand.nextInt(2 * room + 1) - room;
                int z = cz * CELL + CELL / 2 + rand.nextInt(2 * room + 1) - room;
                float off = rand.nextInt(4000) - 2000 + 0.5f;
                if (!is(biomes.getBiomeAtBlock(x, z)) || inBiome(x, z, radius) < 11) continue;
                int water = waterLevel(x, z, radius + BANDS + CLIMB, 8, LAKE_RELIEF, seaLevel);
                if (water == Integer.MIN_VALUE) continue;
                Spring bare = new Spring(Kind.LAKE, x, z, radius, 1.0f, water, deepest(water, 10, seaLevel), off, List.of());
                return new Spring(bare.kind, x, z, radius, 1.0f, water, bare.deepest, off, lakeVents(bare, rand));
            }
        }
        return null;
    }

    private Spring makeSmall(int cx, int cz, int seaLevel) {
        SplittableRandom rand = random(cx, cz, 0x5B13L);
        float roll = (float) rand.nextDouble();
        if (roll > 0.62f) return null;
        boolean geyser = roll < 0.12f;
        float r = geyser ? 2.0f : 3.5f + (float) rand.nextDouble() * 5.0f;
        float scale = geyser ? 0.7f : 0.40f + r * 0.022f;
        float reach = r + (BANDS + CLIMB) * scale;
        int room = (int) Math.floor(SMALL_CELL / 2.0 - reach) - 1;
        if (room < 0) return null;
        int x = cx * SMALL_CELL + SMALL_CELL / 2 + rand.nextInt(2 * room + 1) - room;
        int z = cz * SMALL_CELL + SMALL_CELL / 2 + rand.nextInt(2 * room + 1) - room;
        float off = rand.nextInt(4000) - 2000 + 0.5f;
        float height = 2.6f + (float) rand.nextDouble() * 2.0f;
        if (!is(biomes.getBiomeAtBlock(x, z))) return null;
        Spring lake = lake(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL), seaLevel);
        if (lake != null && Math.hypot(lake.x - x, lake.z - z) < lake.reach() + reach + 2.0f) return null;
        int water = waterLevel(x, z, reach, 3, SMALL_RELIEF, seaLevel);
        if (water == Integer.MIN_VALUE) return null;
        return new Spring(geyser ? Kind.GEYSER : Kind.POOL, x, z, r, scale, water, deepest(water, Math.round(r) + 1, seaLevel), off,
                geyser ? List.of(new Vent(x, z, height)) : List.of());
    }

    /** How deep the bed may lie: never down to sea level, where the terrain fill would put water of its own. */
    private static int deepest(int water, int want, int seaLevel) {
        return Math.max(1, Math.min(want, water - seaLevel - 1));
    }

    /** How many of 16 places on the shore ring lie in the biome. */
    private int inBiome(int x, int z, float radius) {
        int in = 0;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8.0;
            if (is(biomes.getBiomeAtBlock(x + (int) Math.round(Math.cos(a) * radius), z + (int) Math.round(Math.sin(a) * radius)))) in++;
        }
        return in;
    }

    /** One block under the lowest natural ground within {@code reach}, or {@code Integer.MIN_VALUE} where the land is too steep, too low or wet. */
    private int waterLevel(int x, int z, float reach, int step, int relief, int seaLevel) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        int n = (int) Math.ceil(reach / step);
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                float dx = i * step, dz = j * step;
                if (dx * dx + dz * dz > (reach + step) * (reach + step)) continue;
                int wx = x + i * step, wz = z + j * step;
                if (riverNear(wx, wz, step)) return Integer.MIN_VALUE;
                int g = Math.round(biomes.naturalHeight(wx, wz, seaLevel));
                min = Math.min(min, g);
                max = Math.max(max, g);
                if (min < seaLevel + 6 || max - min > relief) return Integer.MIN_VALUE;
                String id = TerraColumns.biomeId(biomes.getBiomeAtBlock(wx, wz));
                if (id.contains("river") || id.contains("beach") || id.contains("shore")) return Integer.MIN_VALUE;
            }
        }
        return min - 1;
    }

    /** Whether a river of {@link TerraRivers} or the cave it runs through a mountain in may come within {@code margin} blocks of a column: it would drain a spring. */
    private boolean riverNear(int wx, int wz, int margin) {
        TerraRivers.Sample river = TerraRivers.at(noise, biomes.getContinents(), wx, wz);
        return river.bank() < margin + (river.tunnel() > 0.0f ? TerraColumns.MOUNTAIN_RIVER_REACH : 0.0f);
    }

    /** Two to four geysers on the sinter of a lake's shores and islands. */
    private List<Vent> lakeVents(Spring s, SplittableRandom rand) {
        List<Vent> vents = new ArrayList<>();
        int want = 2 + rand.nextInt(s.r > 55 ? 3 : 2);
        for (int i = 0; i < 160 && vents.size() < want; i++) {
            double a = rand.nextDouble() * Math.PI * 2.0, q = Math.sqrt(rand.nextDouble()) * (s.r + 6.0);
            int x = s.x + (int) Math.round(Math.cos(a) * q), z = s.z + (int) Math.round(Math.sin(a) * q);
            float height = 2.6f + (float) rand.nextDouble() * 2.6f;
            float d = shore(s, x, z);
            if (d < 7.5f || d > 12.0f) continue;
            boolean free = true;
            for (Vent v : vents) free &= Math.hypot(v.x - x, v.z - z) > 26.0;
            if (free) vents.add(new Vent(x, z, height));
        }
        return List.copyOf(vents);
    }

    // ------------------------------------------------------------------------------------------------------------ shape

    /** Blocks from the shoreline, about: below 0 in the water, above on land. */
    float shore(Spring s, int wx, int wz) {
        float dx = wx - s.x, dz = wz - s.z;
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        if (s.kind != Kind.LAKE) {
            float wave = noise.noise2(wx / (s.r * 1.5f + 2.0f) + s.off, wz / (s.r * 1.5f + 2.0f) - s.off);
            if (s.kind == Kind.GEYSER) return dist * 0.42f + wave * 0.5f + 5.5f; // no water: the sinter lies around the cone, gravel around that
            return Math.max(dist - s.r, dist - s.r * 0.78f + wave * s.r * 0.22f);
        }
        float f = field(s, wx, wz);
        // the field divided by its steepness is the distance to its zero line, so the bands are about as wide everywhere
        float gx = (field(s, wx + 2, wz) - field(s, wx - 2, wz)) * 0.25f;
        float gz = (field(s, wx, wz + 2) - field(s, wx, wz - 2)) * 0.25f;
        float d = f / Math.max(0.55f, (float) Math.sqrt(gx * gx + gz * gz));
        d = Math.max(d, dist - s.r);
        // small yellow islets stand in the shallows
        if (d < -1.5f && d > -6.0f && noise.noise2(wx / 4.3f - 77.0f, wz / 4.3f + s.off) > 0.66f) return 0.2f;
        return d;
    }

    /** The lake's outline as a height field: below 0 is water. Bays, spits and islands from noise, closed off towards the radius. */
    private float field(Spring s, int wx, int wz) {
        float dx = wx - s.x, dz = wz - s.z;
        float e2 = (dx * dx + dz * dz) / (s.r * s.r);
        float wide = 28.0f + 0.26f * s.r;
        float n = noise.noise2(wx / wide + s.off, wz / wide - s.off) * 15.0f
                + noise.noise2(wx / 23.0f - s.off, wz / 23.0f + 41.0f) * 6.5f
                + noise.noise2(wx / 8.0f + 13.0f, wz / 8.0f + s.off) * 1.1f;
        return n - 3.6f + 22.0f * e2 * e2;
    }

    /** Height of the water's bed under a column {@code in} blocks from the shore. */
    private static int bed(Spring s, float in) {
        float w = s.scale;
        // a shelf that carries the yellow mats under shallow water, then the drop into the dark
        float shelf = 1.0f + 0.22f * in / w;
        float deep = Math.max(0.0f, in - 5.5f * w) * (s.kind == Kind.LAKE ? 0.75f : 1.8f);
        return s.water - Math.max(1, Math.min(s.deepest, Math.round(shelf + deep)));
    }

    /** The ground of a column with the spring cut into it; {@code natural} is the ground without. */
    float ground(int wx, int wz, float natural, int seaLevel) {
        Spring s = at(wx, wz, seaLevel);
        return s == null ? natural : ground(s, wx, wz, natural);
    }

    private float ground(Spring s, int wx, int wz, float natural) {
        float d = shore(s, wx, wz);
        if (d < 0.0f) return bed(s, -d);
        float w = s.scale;
        // the bands climb a block or two, in ragged steps
        float step = noise.noise2(wx / 9.0f + 71.0f, wz / 9.0f - 23.0f) * 0.55f;
        float shelf = s.water + Math.max(0.0f, Math.min(2.0f, (d / w - 3.0f) * 0.22f + (d > 2.0f * w ? step : 0.0f)));
        float dist = (float) Math.hypot(wx - s.x, wz - s.z);
        float t = Math.max(smooth(BANDS * w, (BANDS + CLIMB) * w, d), smooth(s.reach() - 0.6f * CLIMB * w, s.reach(), dist));
        float h = shelf + (Math.max(natural, s.water + 1.0f) - shelf) * t;
        for (Vent v : s.vents) {
            float vd = (float) Math.hypot(wx - v.x, wz - v.z);
            if (vd < CONE) h = Math.max(h, s.water + 1.0f + v.height * (1.0f - vd / CONE));
        }
        return h;
    }

    private static final float CONE = 5.0f;

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - a) / (b - a)));
        return t * t * (3.0f - 2.0f * t);
    }

    /** Whether a column is water of a spring, and up to which height: the level, or {@code Integer.MIN_VALUE}. */
    int waterAt(int wx, int wz, int seaLevel) {
        Spring s = at(wx, wz, seaLevel);
        return s != null && shore(s, wx, wz) < 0.0f ? s.water : Integer.MIN_VALUE;
    }

    // ------------------------------------------------------------------------------------------------------------ paint

    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState DARK = Blocks.SMOOTH_BASALT.defaultBlockState();
    private static final BlockState TUFF = Blocks.TUFF.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState PODZOL = Blocks.PODZOL.defaultBlockState();

    /**
     * Lays the bands, the bed and the water of a spring into a column. False where the column is ordinary land (outside every spring, on a wooded
     * island, on the climb back to the land), which the biome's own ground covers.
     */
    boolean paint(TerraColumns.Column col, int wx, int wz, int topY, int seaLevel, int minY) {
        Spring s = at(wx, wz, seaLevel);
        if (s == null) return false;
        float d = shore(s, wx, wz);
        TerraHotSpringBlocks.Palette p = TerraHotSpringBlocks.palette();
        float fine = noise.noise2(wx / 3.1f + 5.0f, wz / 3.1f - 9.0f);
        float wide = noise.noise2(wx / 7.5f - 61.0f, wz / 7.5f + 17.0f);
        if (d < 0.0f) {
            if (topY >= s.water) return false; // a structure's foundation filled the place
            float in = -d / s.scale + fine * 0.7f;
            BlockState bed;
            if (in < 4.2f) bed = redness(s, wx, wz) > 0.45f ? p.amber() : p.yellow();
            else if (in < 5.8f) bed = p.ochre();
            else bed = fine + wide > 0.75f ? p.geyserite() : fine < -0.35f ? TUFF : DARK;
            layer(col, topY, bed, p.geyserite(), minY);
            for (int y = topY + 1; y <= s.water; y++) col.set(y, WATER);
            return true;
        }
        for (Vent v : s.vents) {
            if (Math.hypot(wx - v.x, wz - v.z) < CONE - 0.4f) {
                layer(col, topY, fine > 0.55f ? p.ochre() : p.geyserite(), p.geyserite(), minY);
                return true;
            }
        }
        float at = d / s.scale + fine * 0.55f + wide * 0.9f;
        if (at >= BANDS) return false;
        // whole stretches of shore run redder than others
        float red = redness(s, wx, wz);
        float shift = at + Math.max(0.0f, red) * 3.4f;
        BlockState top;
        if (at < 6.0f) {
            if (shift < 2.7f) top = p.yellow();
            else if (shift < 3.7f) top = p.amber();
            else if (shift < 5.0f) top = p.orange();
            else top = wide > 0.35f && red < 0.2f ? p.ochre() : p.rust();
        } else if (at < 7.7f) {
            top = wide > 0.55f ? p.ochre() : fine < -0.6f ? TUFF : DARK;
        } else if (at < 9.9f) {
            top = fine < -0.72f ? DARK : p.geyserite();
        } else {
            top = fine > 0.4f ? ANDESITE : fine < -0.5f ? TUFF : GRAVEL;
        }
        layer(col, topY, top, top == GRAVEL ? ANDESITE : at < 6.0f ? p.ochre() : top, minY);
        return true;
    }

    private float redness(Spring s, int wx, int wz) {
        return noise.noise2(wx / 47.0f - s.off * 0.5f, wz / 47.0f + 311.0f) * 1.5f - 0.15f;
    }

    /** The biome's own ground: needle litter and bare soil between the grass, soil down every step (it is never bare rock at the foot of a spruce wood). */
    static boolean paintForest(TerraColumns.Column col, NoiseGenerator noise, int wx, int wz, int topY, int maxDiff, int minY) {
        if (maxDiff > 3) return false;
        float wide = noise.noise2(wx / 26.0f + 91.0f, wz / 26.0f - 37.0f) + noise.noise2(wx / 7.0f - 3.0f, wz / 7.0f + 29.0f) * 0.45f;
        BlockState top = maxDiff >= 2 ? (wide > 0.35f ? PODZOL : COARSE) : wide > 0.30f ? PODZOL : wide < -0.62f ? COARSE : GRASS;
        layer(col, topY, top, maxDiff >= 2 ? COARSE : DIRT, minY);
        return true;
    }

    private static void layer(TerraColumns.Column col, int topY, BlockState top, BlockState under, int minY) {
        for (int y = topY; y > topY - 4 && y > minY; y--) {
            BlockState cur = col.get(y);
            if (cur.isAir() || cur.is(Blocks.WATER) || cur.is(Blocks.BEDROCK)) continue;
            col.set(y, y == topY ? top : under);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ geysers

    /** Sets the vents on their cones: they have a block entity, which only the decoration of a chunk can place. */
    static void populateVents(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel) {
        TerraHotSprings springs = biomes.hotSprings();
        BlockState vent = TerraHotSpringBlocks.vent();
        if (vent == null) return; // no registry (unit tests)
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int cx = Math.floorDiv(chunkPos.getMinBlockX(), SMALL_CELL); cx <= Math.floorDiv(chunkPos.getMaxBlockX(), SMALL_CELL); cx++) {
            for (int cz = Math.floorDiv(chunkPos.getMinBlockZ(), SMALL_CELL); cz <= Math.floorDiv(chunkPos.getMaxBlockZ(), SMALL_CELL); cz++) {
                springs.setVents(level, chunkPos, springs.small(cx, cz, seaLevel), vent, seaLevel, p);
            }
        }
        for (int cx = Math.floorDiv(chunkPos.getMinBlockX(), CELL); cx <= Math.floorDiv(chunkPos.getMaxBlockX(), CELL); cx++) {
            for (int cz = Math.floorDiv(chunkPos.getMinBlockZ(), CELL); cz <= Math.floorDiv(chunkPos.getMaxBlockZ(), CELL); cz++) {
                springs.setVents(level, chunkPos, springs.lake(cx, cz, seaLevel), vent, seaLevel, p);
            }
        }
    }

    private void setVents(WorldGenLevel level, ChunkPos chunkPos, Spring s, BlockState vent, int seaLevel, BlockPos.MutableBlockPos p) {
        if (s == null) return;
        for (Vent v : s.vents) {
            if (v.x >> 4 != chunkPos.x() || v.z >> 4 != chunkPos.z()) continue;
            p.set(v.x, biomes.heightAt(v.x, v.z, seaLevel), v.z);
            BlockState there = level.getBlockState(p);
            // the cone may lie under a structure
            if (there == TerraHotSpringBlocks.palette().geyserite() || there == TerraHotSpringBlocks.palette().ochre()) level.setBlock(p, vent, 2);
        }
    }
}
