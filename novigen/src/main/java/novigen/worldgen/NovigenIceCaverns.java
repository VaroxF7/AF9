package novigen.worldgen;

import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.state.BlockState;
import novigen.NovigenIceCaveBlocks;
import novigen.config.NovigenConfig;
import novigen.util.NoiseGenerator;

/**
 * Ice Caverns: huge domed halls deep under snowy and icy land, the big ice caves of Hytale and of real glacier caves. Each hall is an ellipse
 * 60 to 125 blocks wide with a vaulted roof 24 to 46 blocks high, a stepped floor, ice pillars that run from floor to roof, hanging ice masses,
 * and teal pools that fill the low parts of the floor. Written for Novigen, no code of another mod.
 *
 * <p>Halls sit on a jittered grid of 128-block cells (about 70% of the cells under icy land hold one). A hall is a pure function of the
 * position and the seed, so neighbouring chunks agree. The roof stays at least {@link #ROOF_MARGIN} blocks under the lowest ground over the hall,
 * below everything SeedGen reproduces, so LODs and the column parity are untouched. The whole volume is {@code novigen:ice_caves} biome
 * ({@link #contains}), so the dressing, icicles, crystals and plants of that biome grow in it.
 *
 * <p>Pools: water fills a column only where its floor is below the pool level, and every neighbour column's floor is at or above that level or
 * is water too, so a pool is closed by rock. A tunnel of another cave can still open a side; {@link #populateChunk} turns such water into clear ice.
 */
public final class NovigenIceCaverns {

    private NovigenIceCaverns() {}

    static final int CELL = 128;
    /** share of the cells (in percent) that hold a hall when the land above is icy */
    static final int SHARE = 38;
    /** rock between the roof and the ground (SeedGen reproduces the caves down to {@link NovigenCaveField#ENTRANCE_DEPTH}) */
    static final int ROOF_MARGIN = NovigenCaveField.ENTRANCE_DEPTH + 8;
    /** the lowest floor of a hall (the world is at least 64 deep) */
    static final int LOWEST_FLOOR = -40;
    /** lowest ground a hall is built under: no halls under beaches, lowlands next to the sea */
    static final int MIN_GROUND = NovigenBiomeSource.CAVE_SEA_LEVEL + 10;
    static final int MIN_HEIGHT = 12, MAX_HEIGHT = 24;
    /** how many blocks the pool surface lies under the hall's base floor level F: water up to F-1 */
    static final int POOL_TOP_OFFSET = 1;

    /** what a hall makes of a block */
    public static final int NONE = 0, AIR = 1, WATER = 2, PILLAR = 3;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState WATER_STATE = Blocks.WATER.defaultBlockState();
    private static final BlockState ICE = Blocks.ICE.defaultBlockState();
    private static final BlockState PACKED_ICE = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState BLUE_ICE = Blocks.BLUE_ICE.defaultBlockState();

    /** One hall. */
    static final class Hall {
        final int cx, cz, floor, height;
        final float rx, rz, cos, sin;
        final long hash;

        Hall(int cx, int cz, int floor, int height, float rx, float rz, float angle, long hash) {
            this.cx = cx;
            this.cz = cz;
            this.floor = floor;
            this.height = height;
            this.rx = rx;
            this.rz = rz;
            this.cos = (float) Math.cos(angle);
            this.sin = (float) Math.sin(angle);
            this.hash = hash;
        }
    }

    private static final Object NO_HALL = new Object();
    private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Object>> HALLS = new ConcurrentHashMap<>();

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }

    private static long hash(long seed, int a, int b, int salt) {
        return mix(seed * 0x9E3779B97F4A7C15L + a * 0x632BE59BD9B4E019L + b * 0x85157AF5L + salt * 0x27D4EB2F165667C5L);
    }

    private static float unit(long h, int shift) {
        return ((h >>> shift) & 0xFFFFL) / 65536.0f;
    }

    /** The hall of a grid cell, or null. Cached per world seed. */
    static Hall hallOf(NovigenBiomeSource biomes, int gx, int gz) {
        long seed = biomes.seedValue();
        ConcurrentHashMap<Long, Object> cache = HALLS.get(seed);
        if (cache == null) {
            if (HALLS.size() > 3) HALLS.clear();
            cache = HALLS.computeIfAbsent(seed, k -> new ConcurrentHashMap<>());
        }
        long key = ((long) gx << 32) ^ (gz & 0xFFFFFFFFL);
        Object v = cache.get(key);
        if (v == null) {
            Hall h = build(biomes, seed, gx, gz);
            v = h == null ? NO_HALL : h;
            if (cache.size() > 20000) cache.clear();
            cache.put(key, v);
        }
        return v == NO_HALL ? null : (Hall) v;
    }

    private static Hall build(NovigenBiomeSource biomes, long seed, int gx, int gz) {
        long h = hash(seed, gx, gz, 1);
        if (Math.floorMod(h, 100L) >= SHARE) return null;
        int px = gx * CELL + 28 + (int) (unit(h, 8) * (CELL - 56));
        int pz = gz * CELL + 28 + (int) (unit(h, 24) * (CELL - 56));
        if (biomes.iceColdness(px, pz) < 0.85f) return null;
        float rx = 17.0f + unit(h, 40) * 14.0f;
        float rz = 15.0f + unit(h, 12) * 12.0f;
        float angle = unit(h, 28) * (float) Math.PI;
        // the lowest ground over the hall (centre and a ring at 70% of the radius, in the long and short directions)
        int ground = biomes.groundAt(px, pz);
        float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
        for (int ring = 1; ring <= 3; ring++) {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                float k = ring * 0.32f;
                float ux = (float) Math.cos(a) * rx * k, uz = (float) Math.sin(a) * rz * k;
                ground = Math.min(ground, biomes.groundAt(Math.round(px + ux * c - uz * s), Math.round(pz + ux * s + uz * c)));
            }
        }
        if (ground < MIN_GROUND) return null;
        int top = ground - ROOF_MARGIN;
        int height = MIN_HEIGHT + (int) (unit(h, 4) * (MAX_HEIGHT - MIN_HEIGHT));
        int floor = top - height;
        if (floor < LOWEST_FLOOR) {
            height = top - LOWEST_FLOOR;
            floor = LOWEST_FLOOR;
        }
        if (height < MIN_HEIGHT) return null;
        return new Hall(px, pz, floor, height, rx, rz, angle, h);
    }

    /** The cross-section of the halls at one column (the hall with the smallest normalised distance wins). */
    static final class Section {
        final Hall hall;
        final float u;
        final int floorY, ceilY; // air from floorY to ceilY-1
        final int waterTop; // water from floorY to waterTop; below floorY when dry
        final float pillarDist; // distance to the nearest pillar axis, in blocks (MAX_VALUE when none)
        final float pillarRadius;

        Section(Hall hall, float u, int floorY, int ceilY, int waterTop, float pillarDist, float pillarRadius) {
            this.hall = hall;
            this.u = u;
            this.floorY = floorY;
            this.ceilY = ceilY;
            this.waterTop = waterTop;
            this.pillarDist = pillarDist;
            this.pillarRadius = pillarRadius;
        }

        /** what the hall makes of height y of this column (an ice pillar between the floor and the roof) */
        public int cell(int y) {
            if (y < this.floorY || y >= this.ceilY) return NONE;
            if (this.pillarDist < Float.MAX_VALUE) {
                float t = (y - this.floorY) / (float) Math.max(1, this.ceilY - this.floorY);
                float r = this.pillarRadius * (0.62f + 0.75f * Math.abs(2.0f * t - 1.0f)); // wide at both ends, narrow in the middle
                if (this.pillarDist < r) return PILLAR;
            }
            return y <= this.waterTop ? WATER : AIR;
        }
    }

    private static float smooth(float e0, float e1, float v) {
        float t = (v - e0) / (e1 - e0);
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return t * t * (3f - 2f * t);
    }

    /** The hall section of a column, or null when no hall reaches it. */
    static Section sectionAt(NovigenBiomeSource biomes, int x, int z) {
        int gx0 = Math.floorDiv(x, CELL), gz0 = Math.floorDiv(z, CELL);
        NoiseGenerator n = biomes.getTerrainNoise();
        Hall best = null;
        float bestU = 1.0f;
        float warp = Float.NaN;
        for (int gx = gx0 - 1; gx <= gx0 + 1; gx++) {
            for (int gz = gz0 - 1; gz <= gz0 + 1; gz++) {
                Hall h = hallOf(biomes, gx, gz);
                if (h == null) continue;
                float dx = x - h.cx, dz = z - h.cz;
                if (Math.abs(dx) > 84 || Math.abs(dz) > 84) continue;
                float px = dx * h.cos + dz * h.sin, pz = -dx * h.sin + dz * h.cos;
                float u0 = (float) Math.sqrt(px * px / (h.rx * h.rx) + pz * pz / (h.rz * h.rz));
                if (u0 >= 1.3f) continue;
                if (Float.isNaN(warp)) warp = 1.0f + 0.2f * n.noise2(x / 29.0f + 640.0f, z / 29.0f - 90.0f) + 0.08f * n.noise2(x / 9.0f, z / 9.0f + 310.0f);
                float u = u0 / warp;
                if (u < bestU) {
                    bestU = u;
                    best = h;
                }
            }
        }
        if (best == null) return null;
        Hall h = best;
        float u = bestU;
        int base = h.floor;
        // stepped floor: terraces of 0..5 blocks, rising towards the rim like a bowl
        float bump = n.noise2(x / 13.0f + 17.0f, z / 13.0f - 41.0f) * 0.6f + n.noise2(x / 5.5f - 8.0f, z / 5.5f + 20.0f) * 0.25f + 0.5f;
        int rise = Math.round(7.0f * u * u * u * u) + Math.max(0, Math.round(bump * 4.0f));
        // pools: where the pool noise is high, away from the rim
        float lake = smooth(0.1f, 0.4f, n.noise2(x / 33.0f - 205.0f, z / 33.0f + 71.0f)) * (1.0f - smooth(0.55f, 0.82f, u));
        int floorY = base + rise - Math.round(lake * (rise + 4));
        int poolTop = base - POOL_TOP_OFFSET;
        // roof: a dome, with hanging masses of ice
        float dome = h.height * (float) Math.pow(Math.max(0f, 1.0f - u * u), 0.55);
        float hang = n.noise2(x / 7.0f + 90.0f, z / 7.0f - 333.0f) * 0.7f + n.noise2(x / 17.0f - 12.0f, z / 17.0f + 8.0f) * 0.5f;
        int drop = hang > 0.35f ? Math.round((hang - 0.35f) * 11.0f * Math.min(1.0f, dome / 10.0f)) : 0;
        int ceilY = Math.min(base + Math.round(dome) - drop, biomes.groundAt(x, z) - ROOF_MARGIN); // never closer to the ground than the margin
        if (ceilY - floorY < 2) return null;
        // pillars (never in the pools)
        float pd = Float.MAX_VALUE, pr = 0f;
        if (lake == 0.0f && u < 0.9f && ceilY - floorY >= 7) {
            int pgx = Math.floorDiv(x, 17), pgz = Math.floorDiv(z, 17);
            for (int a = pgx - 1; a <= pgx + 1; a++) {
                for (int b = pgz - 1; b <= pgz + 1; b++) {
                    long ph = hash(h.hash, a, b, 7);
                    if (Math.floorMod(ph, 100L) >= 22) continue;
                    float ax = a * 17 + 3 + unit(ph, 8) * 11, az = b * 17 + 3 + unit(ph, 24) * 11;
                    float r = 0.9f + unit(ph, 40) * 1.1f;
                    float d = (float) Math.hypot(x - ax, z - az);
                    if (d < r * 1.5f && d < pd) {
                        pd = d;
                        pr = r;
                    }
                }
            }
        }
        return new Section(h, u, floorY, ceilY, poolTop, pd, pr);
    }

    /** True when a position is inside a hall's volume (floor, air and roof of a column, with one block of rock around), for the biome. */
    public static boolean contains(NovigenBiomeSource biomes, int x, int y, int z) {
        Section s = sectionAt(biomes, x, z);
        return s != null && y >= s.floorY - 1 && y <= s.ceilY;
    }

    /** Carves the hall through one column of a real chunk, after the noise caves. Returns the blocks changed. */
    public static int carve(NovigenColumns.Column col, NovigenBiomeSource biomes, int wx, int wz, int minY) {
        Section s = sectionAt(biomes, wx, wz);
        if (s == null) return 0;
        int changed = 0;
        boolean water = true;
        for (int y = s.floorY; y < s.ceilY; y++) {
            if (y < minY + NovigenCaveField.FLOOR_MARGIN) continue;
            int cell = s.cell(y);
            BlockState cur = col.get(y);
            if (cur.is(Blocks.BEDROCK)) continue;
            switch (cell) {
                case AIR -> col.set(y, CAVE_AIR);
                case WATER -> col.set(y, water ? WATER_STATE : CAVE_AIR);
                case PILLAR -> col.set(y, pillarBlock(wx, y, wz, s));
                default -> {
                    continue;
                }
            }
            changed++;
        }
        // a floor lining: where a noise cave under the hall left air or water below the floor (or under a pool), the hall gets a bed of ice, so
        // no pool and no floor ever hangs over a void (Janne 2026-12-21: pools floated in the air)
        for (int y = s.floorY - 1; y >= Math.max(minY + NovigenCaveField.FLOOR_MARGIN, s.floorY - 3); y--) {
            BlockState cur = col.get(y);
            if (cur.isAir() || cur.is(Blocks.WATER)) {
                col.set(y, PACKED_ICE);
                changed++;
            } else {
                break;
            }
        }
        return changed;
    }

    private static BlockState pillarBlock(int x, int y, int z, Section s) {
        // packed ice with a blue-ice core, a few clear patches
        if (s.pillarDist < s.pillarRadius * 0.45f) return BLUE_ICE;
        long h = hash(x * 31L + z, y, 5, 3);
        return Math.floorMod(h, 9L) == 0 ? ICE : PACKED_ICE;
    }

    /**
     * After the chunk's own dressing: pools whose sides a neighbour's tunnel opened become clear ice, then the crystals and the frost plants grow.
     * Only blocks of this chunk are set.
     */
    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, RandomSource rand) {
        if (!NovigenConfig.generateIceCaverns) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        NoiseGenerator n = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX(), minZ = chunkPos.getMinBlockZ();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = minX + lx, z = minZ + lz;
                Section s = sectionAt(biomes, x, z);
                if (s == null) continue;
                // 1. seal pools
                for (int y = s.floorY; y <= s.waterTop && y < s.ceilY; y++) {
                    if (!level.getBlockState(pos.set(x, y, z)).is(Blocks.WATER)) continue;
                    boolean open = level.getBlockState(side.set(x, y - 1, z)).isAir();
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        if (level.getBlockState(side.setWithOffset(pos, d)).isAir()) open = true;
                    }
                    if (open) level.setBlock(pos, ICE, 2);
                }
                // 2. crystals and plants on the floor, crystals under the roof
                float field = n.noise2(x / 21.0f + 1500.0f, z / 21.0f - 800.0f); // crystal fields
                float garden = n.noise2(x / 15.0f - 300.0f, z / 15.0f + 2600.0f); // frost gardens
                // floor
                int fy = s.floorY;
                if (fy > s.waterTop && s.cell(fy) == AIR) {
                    BlockState below = level.getBlockState(pos.set(x, fy - 1, z));
                    if (below.isFaceSturdy(level, pos, Direction.UP) && level.getBlockState(pos.set(x, fy, z)).isAir()) {
                        float r = rand.nextFloat();
                        pos.set(x, fy, z);
                        if (field > 0.25f && r < 0.07f) {
                            level.setBlock(pos, cluster(NovigenIceCaveBlocks.GLOW_CRYSTAL.get(), Direction.UP), 2);
                        } else if (field > 0.05f && r < 0.06f) {
                            level.setBlock(pos, cluster(NovigenIceCaveBlocks.SMALL_CRYSTAL.get(), Direction.UP), 2);
                        } else if (garden > 0.2f && r < 0.22f) {
                            level.setBlock(pos, NovigenIceCaveBlocks.FROST_FERN.get().defaultBlockState(), 2);
                        } else if (garden > 0.0f && r < 0.03f) {
                            level.setBlock(pos, NovigenIceCaveBlocks.GLIMMERBELL.get().defaultBlockState(), 2);
                        }
                    }
                }
                // roof
                int cy = s.ceilY - 1;
                if (cy > s.floorY && s.cell(cy) == AIR && rand.nextFloat() < (field > 0.0f ? 0.06f : 0.012f)) {
                    BlockState above = level.getBlockState(pos.set(x, cy + 1, z));
                    if (above.isFaceSturdy(level, pos, Direction.DOWN) && level.getBlockState(pos.set(x, cy, z)).isAir()) {
                        Block b = rand.nextInt(3) == 0 ? NovigenIceCaveBlocks.GLOW_CRYSTAL.get() : NovigenIceCaveBlocks.SMALL_CRYSTAL.get();
                        level.setBlock(pos, cluster(b, Direction.DOWN), 2);
                    }
                }
            }
        }
    }

    private static BlockState cluster(Block block, Direction facing) {
        return block.defaultBlockState().setValue(AmethystClusterBlock.FACING, facing);
    }
}
