package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraRibbenBlocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The deep caves that Ribben Lites has eaten into the world under the Acidic Plain, and only there (biome {@code ashfall_terrain:ribben_caves}, see
 * {@link TerraBiomeSource#ribbenAt}): big halls with a red lake, terraces of crusted pools above it and huge leaning shards of crystal whose heart is the liquid itself, held
 * still; and in every other cave there pools of the liquid that fill whatever lies under their level, as the aquifers of the game do.
 *
 * <p>The halls are carved with the other caves ({@link #carve}); the liquid and the shards come with the decoration ({@link #fill}). Halls, shards and levels are pure functions of the
 * seed and the position, and where the liquid would stand beside open air there is a dam of rock in its place, so nothing flows and a chunk needs nothing from its neighbours but their
 * caves. All of it lies deeper than the far terrain shows. Written for Terra, no code of another mod.
 */
public final class TerraRibbenCaverns {
    static final int CELL = 208;
    private static final int JITTER = 32;
    /** Nothing of a hall lies farther from its middle than this. */
    static final int REACH = 116;
    /** The open space of a hall starts this many blocks inside the coast of the island, and its roof comes down to that line over the second number of blocks. */
    private static final float SHORE = 20.0f, SHORE_FADE = 45.0f;
    /** The middle of a hall lies at least this far inside the coast. */
    private static final float INLAND = 45.0f;
    /** The hall under the middle of the island has this much room to the middle of the next one. */
    private static final int APART = 150;
    /** Rock left over a hall, under the lowest ground above it: more than the far terrain looks into. */
    private static final int ROOF_MARGIN = TerraCaveField.ENTRANCE_DEPTH + 8;
    /** The column field is at most this far below 0 in the rock close round a hall; there other caves are closed up to the level of the lake. */
    private static final float SHELL = -0.22f;

    /** Up to here lava runs into the biome from the caves around; there it is Ribben Lites. */
    private static final int LAVA_TOP = -24;
    /** The lowest floor of a hall, just under the lowest other cave. */
    private static final int LOWEST = -89;
    /** The highest roof of a hall under one of the big sulfur caverns, with rock between the two. */
    private static final int UNDER_SULFUR = TerraSulfurSystem.LOWEST_FLOOR - TerraSulfurSystem.BASIN_DEPTH - TerraSulfurSystem.BED - 6;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final Object NOTHING = new Object();

    private TerraRibbenCaverns() {}

    // ------------------------------------------------------------------ the halls

    /** A tapered prism with six sides, from a point on its axis inside the rock to its tip. */
    private static final class Shard {
        final float x, y, z, dx, dy, dz, ux, uy, uz, vx, vy, vz, length, radius;
        final int minX, maxX, minZ, maxZ;

        Shard(float x, float y, float z, float dx, float dy, float dz, float length, float radius, float turn) {
            float s = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            this.x = x;
            this.y = y;
            this.z = z;
            this.dx = dx / s;
            this.dy = dy / s;
            this.dz = dz / s;
            this.length = length;
            this.radius = radius;
            // two directions across the axis
            float ax = Math.abs(this.dy) > 0.9f ? 1.0f : 0.0f, ay = 1.0f - ax;
            float px = ay * this.dz, py = -ax * this.dz, pz = ax * this.dy - ay * this.dx, p = (float) Math.sqrt(px * px + py * py + pz * pz);
            px /= p;
            py /= p;
            pz /= p;
            float qx = this.dy * pz - this.dz * py, qy = this.dz * px - this.dx * pz, qz = this.dx * py - this.dy * px;
            float c = (float) Math.cos(turn), n = (float) Math.sin(turn);
            this.ux = c * px + n * qx;
            this.uy = c * py + n * qy;
            this.uz = c * pz + n * qz;
            this.vx = c * qx - n * px;
            this.vy = c * qy - n * py;
            this.vz = c * qz - n * pz;
            float ex = x + this.dx * length, ez = z + this.dz * length, wide = radius * 1.2f + 1.0f;
            this.minX = (int) Math.floor(Math.min(x, ex) - wide);
            this.maxX = (int) Math.ceil(Math.max(x, ex) + wide);
            this.minZ = (int) Math.floor(Math.min(z, ez) - wide);
            this.maxZ = (int) Math.ceil(Math.max(z, ez) + wide);
        }

        /** 0 outside, 1 the clear crystal, 2 its red heart. */
        int at(int bx, int by, int bz) {
            float rx = bx - this.x, ry = by - this.y, rz = bz - this.z;
            float along = rx * this.dx + ry * this.dy + rz * this.dz;
            if (along < 0.0f || along > this.length) return 0;
            float from = along / this.length;
            float r = this.radius * (from < 0.45f ? 0.86f + 0.31f * from : 1.0f - (from - 0.45f) / 0.55f); // widest a little below its middle, then to a point
            float a = rx * this.ux + ry * this.uy + rz * this.uz, b = rx * this.vx + ry * this.vy + rz * this.vz;
            float across = Math.max(Math.abs(a), 0.5f * Math.abs(a) + 0.866f * Math.abs(b));
            if (across > Math.max(0.45f, r)) return 0;
            return r > 1.5f && across < r * 0.48f && from < 0.80f ? 2 : 1;
        }
    }

    /** One hall. */
    static final class Hall {
        final int x, z, base, lake;
        final float high;
        final long hash;
        final float[][] lobes;
        final List<Shard> shards = new ArrayList<>();

        private Hall(int x, int z, int base, float high, long hash) {
            this.x = x;
            this.z = z;
            this.base = base;
            this.lake = base + 3;
            this.high = high;
            this.hash = hash;
            int count = 3 + (int) (unit(1) * 3.99f);
            this.lobes = new float[count][];
            float turn = unit(2) * 6.2831853f, px = x, pz = z;
            for (int i = 0; i < count; i++) {
                float r = 23.0f + 19.0f * unit(10 + i);
                if (i > 0) { // strung along a bent line, so a hall has bays and does not end in a circle
                    turn += (unit(20 + i) - 0.5f) * 2.2f;
                    px += (float) Math.cos(turn) * r * 0.95f;
                    pz += (float) Math.sin(turn) * r * 0.95f;
                }
                this.lobes[i] = new float[] {px, pz, r};
            }
            // moved so that the string lies round the middle
            float mx = 0.0f, mz = 0.0f;
            for (float[] l : this.lobes) {
                mx += l[0] / count;
                mz += l[1] / count;
            }
            // and drawn together where the string is too long: the wall lies at most half a radius outside a lobe
            float fit = 1.0f;
            for (float[] l : this.lobes) {
                l[0] -= mx;
                l[1] -= mz;
                fit = Math.min(fit, (REACH - 2.0f - 1.55f * l[2]) / Math.max(1.0f, Math.max(Math.abs(l[0]), Math.abs(l[1]))));
            }
            for (float[] l : this.lobes) {
                l[0] = x + l[0] * fit;
                l[1] = z + l[1] * fit;
            }
        }

        float unit(int salt) {
            return TerraIceSystem.unit(this.hash, salt);
        }

        boolean covers(int wx, int wz) {
            return Math.abs(wx - this.x) <= REACH && Math.abs(wz - this.z) <= REACH;
        }

        /** How far inside the hall a column lies: 0 at its wall, near 1 in the middle, negative in the rock. */
        private float field(TerraBiomeSource biomes, int wx, int wz) {
            NoiseGenerator n = biomes.getTerrainNoise();
            float f = -1.0f;
            for (float[] l : this.lobes) {
                float dx = wx - l[0], dz = wz - l[1], d = 1.0f - (float) Math.sqrt(dx * dx + dz * dz) / l[2];
                f = f < -0.9f ? d : -TerraTerrain.smin(-f, -d, 0.35f);
            }
            if (f < -0.6f) return f;
            f += 0.20f * n.noise2(wx / 25.0f + 91.0f, wz / 25.0f - 13.0f) + 0.08f * n.noise2(wx / 8.0f - 3.0f, wz / 8.0f + 55.0f);
            if (f <= SHELL) return f;
            // the wall follows the coast of the island: nothing of a hall lies under the sea
            return TerraTerrain.smin(f, (biomes.acidicInland(wx, wz) - SHORE) / SHORE_FADE, 0.2f);
        }

        /** The hall at a column, or null where it leaves the rock as it is. */
        Column column(TerraBiomeSource biomes, int wx, int wz) {
            float f = field(biomes, wx, wz);
            return f <= SHELL ? null : new Column(this, biomes.getTerrainNoise(), wx, wz, f);
        }

        private void grow(TerraBiomeSource biomes) {
            int clusters = 11 + (int) (unit(3) * 7.0f);
            for (int i = 0; i < clusters; i++) {
                long h = TerraIceSystem.hash(this.hash, i, 5, 11);
                float[] lobe = this.lobes[i % this.lobes.length];
                float turn = TerraIceSystem.unit(h, 1) * 6.2831853f, cos = (float) Math.cos(turn), sin = (float) Math.sin(turn), kind = TerraIceSystem.unit(h, 2);
                int far = 0;
                if (kind < 0.40f) { // from the foot of the wall
                    while (far < 90 && field(biomes, Math.round(lobe[0] + cos * far), Math.round(lobe[1] + sin * far)) > 0.10f) far += 2;
                } else {
                    far = Math.round(lobe[2] * 0.75f * (float) Math.sqrt(TerraIceSystem.unit(h, 3)));
                }
                int ax = Math.round(lobe[0] + cos * far), az = Math.round(lobe[1] + sin * far);
                Column c = column(biomes, ax, az);
                if (c == null || c.roof - c.floor < 9) continue;
                boolean hangs = kind > 0.72f;
                float lean = kind < 0.40f ? 0.85f + 0.5f * TerraIceSystem.unit(h, 4) : 0.15f + 0.6f * TerraIceSystem.unit(h, 4);
                // from the wall it leans into the hall, elsewhere anywhere
                float to = kind < 0.40f ? turn + 3.1415927f + (TerraIceSystem.unit(h, 5) - 0.5f) * 1.1f : TerraIceSystem.unit(h, 5) * 6.2831853f;
                float size = 0.62f + 0.75f * TerraIceSystem.unit(h, 6);
                int members = 2 + (int) (TerraIceSystem.unit(h, 7) * 3.99f);
                for (int k = 0; k < members; k++) {
                    int s = 20 + k * 8;
                    float share = k == 0 ? 1.0f : 0.38f + 0.42f * TerraIceSystem.unit(h, s);
                    float away = k == 0 ? to : to + (TerraIceSystem.unit(h, s + 1) - 0.5f) * 4.2f, tilt = k == 0 ? lean : lean * 0.5f + 0.75f * TerraIceSystem.unit(h, s + 2);
                    float length = Math.min((c.roof - c.floor) * 0.92f, (hangs ? 15.0f : 22.0f)) * size * share + 4.0f, radius = 0.8f + 2.5f * size * share;
                    float bx = ax + (k == 0 ? 0.0f : (TerraIceSystem.unit(h, s + 3) - 0.5f) * 6.0f), bz = az + (k == 0 ? 0.0f : (TerraIceSystem.unit(h, s + 4) - 0.5f) * 6.0f);
                    float up = (float) Math.cos(tilt), out = (float) Math.sin(tilt);
                    this.shards.add(new Shard(bx, hangs ? c.roof + 3.0f : c.floor - 3.0f, bz, (float) Math.cos(away) * out, hangs ? -up : up, (float) Math.sin(away) * out, length, radius,
                            TerraIceSystem.unit(h, s + 5) * 3.0f));
                }
            }
        }

        /** What of a shard stands at a place of the hall, 0 for nothing. */
        int shardAt(int bx, int by, int bz) {
            int best = 0;
            for (Shard s : this.shards) {
                if (bx < s.minX || bx > s.maxX || bz < s.minZ || bz > s.maxZ) continue;
                best = Math.max(best, s.at(bx, by, bz));
                if (best == 2) break;
            }
            return best;
        }

        boolean shardsNear(int bx, int bz) {
            for (Shard s : this.shards) if (bx >= s.minX && bx <= s.maxX && bz >= s.minZ && bz <= s.maxZ) return true;
            return false;
        }
    }

    /** A hall at one column: solid up to {@link #floor}, open up to {@link #roof}, the liquid up to {@link #liquid} (never higher than the floor where there is none). */
    static final class Column {
        final Hall hall;
        final int floor, roof, liquid;
        /** false in the rock round the hall */
        final boolean open;
        /** the lip of a pool */
        final boolean rim;

        private Column(Hall hall, NoiseGenerator n, int wx, int wz, float f) {
            this.hall = hall;
            this.open = f > 0.0f;
            if (!this.open) {
                this.floor = this.roof = hall.base;
                this.liquid = Integer.MIN_VALUE;
                this.rim = false;
                return;
            }
            float ground = hall.base + 0.6f + 9.5f * (1.0f - TerraTerrain.smooth(0.03f, 0.60f, f)) + 7.0f * n.noise2(wx / 31.0f - 71.0f, wz / 31.0f + 29.0f) + 1.4f * n.noise2(wx / 11.0f + 7.0f, wz / 11.0f + 2.0f);
            ground = Math.max(ground, hall.base - 5.0f);
            float step = ground / 2.0f, tread = (float) Math.floor(step), in = step - tread;
            int top = Math.round(2.0f * (tread + TerraTerrain.smooth(0.0f, 0.24f, in)));
            boolean pool = false, lip = false;
            if (top > hall.lake) {
                float wet = n.noise2(wx / 15.0f + 37.0f, wz / 15.0f + 63.0f);
                pool = in > 0.40f && in < 0.90f && wet > -0.05f;
                lip = !pool && in > 0.22f && wet > -0.20f;
                if (pool) top--;
            }
            this.floor = Math.max(top, LOWEST);
            this.rim = lip;
            this.liquid = pool ? top + 1 : hall.lake;
            float up = TerraTerrain.smooth(0.0f, 0.62f, f);
            int high = Math.round(hall.base + 6.0f + (hall.high - 6.0f) * (0.25f * (float) Math.sqrt(up) + 0.75f * up) + 3.6f * n.noise2(wx / 17.0f - 19.0f, wz / 17.0f + 5.0f)
                    + 1.5f * n.noise2(wx / 6.0f + 33.0f, wz / 6.0f - 71.0f));
            this.roof = Math.max(this.floor, Math.min(high, Math.round(hall.base + hall.high)));
        }

        boolean wet(int y) {
            return y > this.floor && y <= this.liquid && y <= this.roof;
        }
    }

    private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Object>> HALLS = new ConcurrentHashMap<>();

    /** The hall of a grid cell, or null. */
    static Hall hallOf(TerraBiomeSource biomes, int gx, int gz) {
        if (biomes.acidicAt(gx * CELL + CELL / 2, gz * CELL + CELL / 2) == null) return null; // no island near: nearly everywhere
        long seed = biomes.seedValue();
        ConcurrentHashMap<Long, Object> known = HALLS.get(seed);
        if (known == null) {
            if (HALLS.size() > 3) HALLS.clear();
            known = HALLS.computeIfAbsent(seed, k -> new ConcurrentHashMap<>());
        }
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) gx << 32) ^ (gz & 0xFFFFFFFFL));
        Object hall = known.get(key);
        if (hall == null) {
            Hall built = build(biomes, seed, gx, gz);
            if (known.size() > 20000) known.clear();
            known.put(key, hall = built == null ? NOTHING : built);
        }
        return hall == NOTHING ? null : (Hall) hall;
    }

    private static Hall build(TerraBiomeSource biomes, long seed, int gx, int gz) {
        long h = TerraIceSystem.hash(seed, gx, gz, 0x52424C);
        int x = gx * CELL + CELL / 2 + Math.round((TerraIceSystem.unit(h, 40) * 2.0f - 1.0f) * JITTER), z = gz * CELL + CELL / 2 + Math.round((TerraIceSystem.unit(h, 41) * 2.0f - 1.0f) * JITTER);
        TerraAcidicPlain.Site island = biomes.acidicAt(gx * CELL + CELL / 2, gz * CELL + CELL / 2);
        if (island == null) return null;
        if (Math.floorDiv(island.x, CELL) == gx && Math.floorDiv(island.z, CELL) == gz) { // every island has a hall under its middle
            x = island.x;
            z = island.z;
        } else if (island.distance(x, z) < APART) {
            return null;
        }
        if (biomes.acidicInland(x, z) < INLAND) return null;
        // room under the lowest ground over it, sea floors included
        int ground = Integer.MAX_VALUE;
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) ground = Math.min(ground, biomes.groundAt(x + i * REACH / 4, z + j * REACH / 4));
        int base = -83 + (int) (TerraIceSystem.unit(h, 42) * 26.0f);
        float high = Math.min(24.0f + 17.0f * TerraIceSystem.unit(h, 43), ground - ROOF_MARGIN - base);
        if (TerraSulfurCaverns.near(biomes, x, z, REACH + TerraSulfurSystem.REACH)) high = Math.min(high, UNDER_SULFUR - base);
        if (high < 17.0f) return null;
        Hall hall = new Hall(x, z, base, high, h);
        hall.grow(biomes);
        return hall;
    }

    private record Around(long seed, int gx, int gz, Hall[] halls) {}

    /** the last nine cells asked for: a chunk asks thousands of times for the same */
    private static volatile Around last;

    private static Hall[] around(TerraBiomeSource biomes, int gx, int gz) {
        Around known = last;
        long seed = biomes.seedValue();
        if (known != null && known.gx == gx && known.gz == gz && known.seed == seed) return known.halls;
        List<Hall> found = new ArrayList<>(9);
        for (int x = gx - 1; x <= gx + 1; x++) {
            for (int z = gz - 1; z <= gz + 1; z++) {
                Hall hall = hallOf(biomes, x, z);
                if (hall != null) found.add(hall);
            }
        }
        Hall[] halls = found.toArray(Hall[]::new);
        last = new Around(seed, gx, gz, halls);
        return halls;
    }

    /** The hall at a column (its open space first, then the rock round it), or null. */
    static Column columnAt(TerraBiomeSource biomes, int wx, int wz) {
        Column shell = null;
        for (Hall hall : around(biomes, Math.floorDiv(wx, CELL), Math.floorDiv(wz, CELL))) {
            if (!hall.covers(wx, wz)) continue;
            Column c = hall.column(biomes, wx, wz);
            if (c == null) continue;
            if (c.open) return c;
            shell = c;
        }
        return shell;
    }

    /** True in and close round the open space of a hall, for the biome. */
    public static boolean contains(TerraBiomeSource biomes, int x, int y, int z) {
        if (y > -10 || y < -96) return false;
        for (Hall hall : around(biomes, Math.floorDiv(x, CELL), Math.floorDiv(z, CELL))) {
            if (!hall.covers(x, z) || y < hall.base - 8 || y > hall.base + hall.high + 5) continue;
            Column c = hall.column(biomes, x, z);
            if (c != null && (!c.open || y >= c.floor - 5 && y <= c.roof + 5)) return true;
        }
        return false;
    }

    /** Hollows the hall in one column, after every other cave. Its bed is closed, and so is the rock round the lake. */
    public static void carve(TerraColumns.Column col, TerraBiomeSource biomes, int wx, int wz, int highest) {
        Column c = columnAt(biomes, wx, wz);
        if (c == null) return;
        if (!c.open) {
            for (int y = c.hall.base - 6; y <= c.hall.lake + 1; y++) close(col, y);
            return;
        }
        for (int y = c.floor - 4; y <= c.floor; y++) close(col, y);
        for (int y = c.floor + 1; y <= Math.min(c.roof, highest); y++) {
            BlockState now = col.get(y);
            if (!now.isAir() && !now.is(Blocks.BEDROCK)) col.set(y, CAVE_AIR);
        }
    }

    private static void close(TerraColumns.Column col, int y) {
        BlockState now = col.get(y);
        if (now.isAir() || !now.getFluidState().isEmpty() || now.is(Blocks.LAVA) || now.is(Blocks.WATER)) col.set(y, y < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE);
    }

    // ------------------------------------------------------------------ the aquifers

    /** Size of the areas that share one level. */
    private static final int LAKE_CELL = 46;
    private static final float DRY = 0.50f;

    /** The level up to which the liquid fills the caves of the biome at a column, or {@link Integer#MIN_VALUE} where they are dry. Pure. */
    static int level(long seed, int x, int z) {
        int gx = Math.floorDiv(x, LAKE_CELL), gz = Math.floorDiv(z, LAKE_CELL);
        long best = 0L;
        double near = Double.MAX_VALUE;
        for (int i = gx - 1; i <= gx + 1; i++) {
            for (int j = gz - 1; j <= gz + 1; j++) {
                long h = TerraIceSystem.hash(seed ^ 0x41515549L, i, j, 7);
                double dx = (i + 0.15 + 0.7 * TerraIceSystem.unit(h, 1)) * LAKE_CELL - x, dz = (j + 0.15 + 0.7 * TerraIceSystem.unit(h, 2)) * LAKE_CELL - z, d = dx * dx + dz * dz;
                if (d < near) {
                    near = d;
                    best = h;
                }
            }
        }
        if (TerraIceSystem.unit(best, 3) < DRY) return Integer.MIN_VALUE;
        float deep = TerraIceSystem.unit(best, 4);
        return -84 + Math.round(52.0f * deep * deep);
    }

    // ------------------------------------------------------------------ decoration

    /** What the liquid has to know of a chunk and its rim. */
    /** The boxes of the pieces of all structures in and right beside a chunk: a mineshaft that meets a hall is neither filled nor overgrown, but the hall around it is. */
    static List<BoundingBox> pieces(WorldGenLevel level, ChunkPos chunk) {
        List<BoundingBox> boxes = new ArrayList<>();
        Set<StructureStart> seen = new HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.getChunk(chunk.x() + dx, chunk.z() + dz, ChunkStatus.STRUCTURE_REFERENCES).getAllReferences().forEach((structure, from) -> {
                    for (long at : from) {
                        int x = ChunkPos.getX(at), z = ChunkPos.getZ(at);
                        if (Math.abs(x - chunk.x()) > 8 || Math.abs(z - chunk.z()) > 8) continue; // a neighbour's reference beyond the region this chunk may read
                        StructureStart start = level.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
                        if (start == null || start.getBoundingBox().minY() > 0 || !seen.add(start)) continue;
                        for (StructurePiece piece : start.getPieces()) {
                            BoundingBox box = piece.getBoundingBox();
                            if (box.intersects(chunk.getMinBlockX() - 2, chunk.getMinBlockZ() - 2, chunk.getMaxBlockX() + 2, chunk.getMaxBlockZ() + 2)) boxes.add(box);
                        }
                    }
                });
            }
        }
        return boxes;
    }

    static boolean inside(List<BoundingBox> boxes, int x, int y, int z) {
        for (BoundingBox b : boxes) if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ() && y >= b.minY() && y <= b.maxY()) return true;
        return false;
    }

    private static final class Fill {
        private static final int WIDE = 18;
        final WorldGenLevel level;
        final TerraBiomeSource biomes;
        final int minX, minZ;
        final Holder<Biome> biome;
        final List<BoundingBox> built;
        final Column[] halls = new Column[WIDE * WIDE];
        final int[] levels = new int[WIDE * WIDE];
        final ChunkAccess[] chunks = new ChunkAccess[9];
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int highest = Integer.MIN_VALUE;

        Fill(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, Holder<Biome> biome, List<BoundingBox> built) {
            this.level = level;
            this.biomes = biomes;
            this.built = built;
            this.minX = chunk.getMinBlockX();
            this.minZ = chunk.getMinBlockZ();
            this.biome = biome;
            for (int i = 0; i < 9; i++) this.chunks[i] = TerraSections.chunkAt(level, chunk.x() + i / 3 - 1, chunk.z() + i % 3 - 1);
            for (int i = 0; i < WIDE; i++) {
                for (int j = 0; j < WIDE; j++) {
                    Column c = this.halls[i * WIDE + j] = columnAt(biomes, this.minX + i - 1, this.minZ + j - 1);
                    this.levels[i * WIDE + j] = level(biomes.seedValue(), this.minX + i - 1, this.minZ + j - 1);
                    this.highest = Math.max(this.highest, Math.max(this.levels[i * WIDE + j], c != null && c.open ? c.roof + 3 : Integer.MIN_VALUE));
                }
            }
        }

        private int index(int x, int z) {
            return (x - this.minX + 1) * WIDE + z - this.minZ + 1;
        }

        Column hall(int x, int z) {
            return this.halls[index(x, z)];
        }

        boolean mine(int x, int y, int z) {
            ChunkAccess chunk = this.chunks[((x >> 4) - (this.minX >> 4) + 1) * 3 + (z >> 4) - (this.minZ >> 4) + 1];
            return chunk != null && this.biomes.cellBiomeAt(x, y, z) == this.biome;
        }

        /** Whether the liquid wants to stand in the open space at a place. */
        boolean wet(int x, int y, int z) {
            if (inside(this.built, x, y, z)) return false;
            Column c = hall(x, z);
            if (c != null && c.open && y >= c.floor && y <= c.roof) return c.wet(y);
            if (c != null && y <= c.hall.lake + 1) return false;
            return y <= this.levels[index(x, z)] && mine(x, y, z);
        }

        /** Whether the liquid would run out at a place beside it: open space that it does not fill, or lava outside the biome (inside it is replaced). */
        boolean leaks(int x, int y, int z) {
            BlockState s = this.level.getBlockState(this.pos.set(x, y, z));
            if (s.is(Blocks.LAVA) || s.is(Blocks.WATER)) return !mine(x, y, z);
            return open(s) && (!wet(x, y, z) || geode(x, y, z, s));
        }

        /** The air in a geode of a neighbour chunk: plain air, which no cave has. Only a section of nothing but cave air answers with plain air, too. */
        boolean geode(int x, int y, int z, BlockState s) {
            if (!s.is(Blocks.AIR)) return false;
            ChunkAccess chunk = this.chunks[((x >> 4) - (this.minX >> 4) + 1) * 3 + (z >> 4) - (this.minZ >> 4) + 1];
            return chunk != null && !chunk.getSection(chunk.getSectionIndex(y)).hasOnlyAir();
        }
    }

    /** Open space, also with a plant, a slab or a shard in it, which a neighbour chunk may have put there already. */
    private static boolean open(BlockState s) {
        return s.isAir() || !TerraRibbenBlocks.is(s, TerraRibbenBlocks.LIQUID_BLOCK) && TerraCaveBiomes.isCaveSpace(s);
    }

    private static BlockState state(RegistryObject<? extends Block> block) {
        return block.get().defaultBlockState();
    }

    /** The liquid in the halls and the other caves of the biome, the dams that hold it, the crust of the pools and the big shards, in this chunk only. */
    static void fill(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes) {
        Holder<Biome> biome = biomes.ribbenCaves().orElse(null);
        if (biome == null || !TerraRibbenBlocks.LIQUID_BLOCK.isPresent()) return;
        ChunkAccess access = TerraSections.chunkAt(level, chunk.x(), chunk.z());
        if (access == null) return;
        boolean any = false;
        for (LevelChunkSection section : access.getSections()) any |= section.getBiomes().maybeHas(h -> h == biome);
        if (!any) return;
        Fill f = new Fill(level, chunk, biomes, biome, pieces(level, chunk));
        BlockState liquid = state(TerraRibbenBlocks.LIQUID_BLOCK), crust = state(TerraRibbenBlocks.CRUST), dam = state(TerraRibbenBlocks.CORRODED_ROCK),
                clear = state(TerraRibbenBlocks.CRYSTAL), heart = state(TerraRibbenBlocks.SOLID), soaked = state(TerraRibbenBlocks.SOAKED_ROCK);
        NoiseGenerator n = biomes.getTerrainNoise();
        TerraSections caves = new TerraSections(level, s -> s.isAir() || s.is(Blocks.LAVA)); // a section of nothing but cave air says it holds plain air
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bottom = level.getMinY() + 5;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                Column c = f.hall(x, z);
                boolean hall = c != null && c.open, shards = hall && c.hall.shardsNear(x, z);
                int top = Math.max(Math.max(f.levels[f.index(x, z)], LAVA_TOP), hall ? c.roof + 3 : Integer.MIN_VALUE);
                for (int y = caves.up(x, bottom, z); y != TerraSections.NONE_ABOVE && y <= top; y = caves.up(x, y + 1, z)) {
                    BlockState now = level.getBlockState(pos.set(x, y, z));
                    if (now.is(Blocks.LAVA) ? !f.mine(x, y, z) : !now.isAir() || f.geode(x, y, z, now) || !f.wet(x, y, z)) continue;
                    boolean held = !f.leaks(x, y - 1, z);
                    for (Direction d : Direction.Plane.HORIZONTAL) held = held && !f.leaks(x + d.getStepX(), y, z + d.getStepZ());
                    level.setBlock(pos.set(x, y, z), held ? liquid : f.wet(x, y + 1, z) ? dam : crust, 2);
                }
                if (!hall) continue;
                // the bed: crusted lips round the pools, the rock under the liquid soaked in broad patches
                if (c.rim || c.liquid > c.floor) {
                    BlockState bed = c.rim ? crust : c.liquid == c.floor + 1 && c.floor > c.hall.lake ? crust : n.noise2(x / 14.0f + 5.0f, z / 14.0f) > 0.05f ? soaked : dam;
                    if (TerraCaveBiomes.isRock(level.getBlockState(pos.set(x, c.floor, z)))) level.setBlock(pos, bed, 2);
                }
                if (!shards) continue;
                for (int y = Math.max(bottom, c.floor - 3); y <= c.roof + 3; y++) {
                    int part = c.hall.shardAt(x, y, z);
                    if (part == 0 || inside(f.built, x, y, z)) continue;
                    BlockState now = level.getBlockState(pos.set(x, y, z));
                    if (now.is(Blocks.BEDROCK) || !open(now) && !now.is(liquid.getBlock()) && !TerraCaveBiomes.isRock(now) && !TerraRibbenBlocks.isMaterial(now)) continue;
                    level.setBlock(pos, part == 2 ? heart : clear, 2);
                }
            }
        }
    }
}
