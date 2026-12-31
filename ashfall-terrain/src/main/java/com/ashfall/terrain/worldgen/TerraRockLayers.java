package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.TerraRocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Stone regions (own algorithm; the rock blocks and textures come from TFC, EUPL-1.2): the stone layer is split into regions of about
 * 16x16 chunks, each with one main stone picked from the climate of the region's centre (desert, temperate, cold, coast), see
 * docs/ashfall_terrain-stone-regions.md. Region borders are smooth rounded blobs. Runs AFTER the biome decoration, so GregTechCEu's ore veins (which target plain stone)
 * are already in place and keep working: only plain stone above y 0 is replaced, ore blocks, deepslate, dirt and caves stay.
 * About one layer in five stays vanilla stone.
 */
public final class TerraRockLayers {

    private TerraRockLayers() {}

    private static long mix(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return h;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, BlockState> STATES = new java.util.concurrent.ConcurrentHashMap<>();

    /** The raw block of a rock, or null for null and where the registry is not available (unit tests). */
    static BlockState stateOf(String rock) {
        if (rock == null) return null;
        BlockState st = STATES.get(rock);
        if (st == null) {
            st = TerraRocks.raw(rock);
            if (st != null) STATES.put(rock, st);
        }
        return st;
    }

    // ---- stone regions: one main stone per region of about 16x16 chunks, chosen by the climate at the region's centre
    /** Region size in blocks (16 chunks). */
    static final int REGION = 256;
    private static final float JITTER = 0.34f; // region centres move this far (in regions) from the grid, so the blobs are not squares

    /** Climate groups: index into {@link #TABLES}. */
    static final int TEMPERATE = 0, COLD = 1, DESERT = 2, COAST = 3, ARCTIC = 4;

    /** Rock and weight pairs per climate group; a null rock is vanilla stone. See docs/ashfall_terrain-stone-regions.md. */
    private static final String[][] TABLE_ROCKS = {
        {null, "granite", "gabbro", "andesite", "shale", "dolomite", "rhyolite", "chalk", "quartzite", "phyllite", "schist", "gneiss", "marble", "diorite", "slate"},
        {"marble", null, "shale", "dolomite", "granite", "rhyolite", "diorite", "gneiss", "slate", "quartzite", "basalt"},
        {"claystone", "conglomerate", "limestone", "chert", "chalk", "dolomite", "basalt", "rhyolite", "quartzite"},
        {"limestone", "chalk", "basalt", null, "claystone", "dacite", "conglomerate"},
        {"gabbro", "basalt", "shale", "andesite", "phyllite", "slate"}, // the old shield under the ice of the Arctic: dark grey, so the snow stands out
    };
    private static final int[][] TABLE_WEIGHTS = {
        {3, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 1, 1, 1, 1},
        {3, 3, 3, 3, 3, 2, 2, 2, 1, 1, 1},
        {3, 3, 3, 2, 2, 2, 1, 1, 1},
        {3, 3, 3, 2, 2, 1, 1},
        {5, 4, 4, 3, 1, 1},
    };

    /** The climate group of a place: cold below -0.2, desert when hot and dry, temperate otherwise. */
    static int groupOf(double temp, double rain) {
        if (temp < -0.2) return COLD;
        if (temp > 0.25 && rain < -0.05) return DESERT;
        return TEMPERATE;
    }

    /** The rock (null = vanilla stone) of a region: its climate group's weighted table, with one region in five using a neighbouring climate's table. */
    static String rockOfRegion(long hash, int group) {
        return pick(hash, tableOf(hash, group));
    }

    /** The climate table a region uses: its own, or (one region in five) a neighbouring climate's. */
    static int tableOf(long hash, int group) {
        if (group == COAST || group == ARCTIC) return group;
        if (((hash >>> 40) & 0xFF) < 51) { // one in five: a stone from another climate, so a far-away rock sometimes turns up (travel)
            return (group + 1 + (int) ((hash >>> 48) % 2)) % 3;
        }
        return group;
    }

    /** A weighted pick from one climate table (null = vanilla stone), by the bits 8 and up of {@code hash}. */
    static String pick(long hash, int table) {
        String[] rocks = TABLE_ROCKS[table];
        int[] w = TABLE_WEIGHTS[table];
        int sum = 0;
        for (int v : w) sum += v;
        int r = (int) ((hash >>> 8) % sum);
        for (int i = 0; i < rocks.length; i++) {
            r -= w[i];
            if (r < 0) return rocks[i];
        }
        return null;
    }

    // ---- strata: inside a region the stone lies in thick, dipping beds with ragged, wavy boundaries (no dikes, no straight stripes)
    /** Bed thickness in blocks, by region: 12 to 26. */
    static int bedThickness(long hash) {
        return 12 + (int) ((hash >>> 20 & 0xFFFF) % 15);
    }

    /** Dip direction (unit vector in x, z) for a region, taken from its hash. */
    static float[] dipDirection(long hash) {
        double angle = ((hash >>> 32) & 0xFFFF) / 65536.0 * Math.PI * 2.0;
        return new float[] {(float) Math.cos(angle), (float) Math.sin(angle)};
    }

    /** Dip of the beds in blocks of height per block along, by region: 0.25 to 0.7 (14 to 35 degrees), so beds visibly slope across slopes. */
    static float dipSlope(long hash) {
        return 0.25f + 0.45f * ((hash >>> 12 & 0xFFFF) / 65535.0f);
    }

    /** Height of the gentle folds in blocks. */
    static final float DOME_HEIGHT = 12.0f;
    /** Height of the ragged warp of the bed boundaries, in blocks. */
    static final float RAGGED = 7.0f;

    /**
     * The folded bed surface without the regional dip: a broad, low undulation plus wobble, so the bands bend over peaks but are not
     * regular domes. Function of x and z only (one value per column).
     */
    static float foldOffset(NoiseGenerator noise, int x, int z) {
        return DOME_HEIGHT * noise.noise2(x / 140.0f + 17.0f, z / 140.0f - 31.0f)
                + 8.0f * noise.noise2(x / 45.0f + 311.0f, z / 45.0f - 113.0f) + 1.5f * noise.noise2(x / 7.0f - 29.0f, z / 7.0f + 43.0f);
    }

    /**
     * The rock of bed number {@code bed} of a region: the region's main rock for most beds, the others a weighted pick from the
     * same climate table, so a region is dominated by its stone but cliffs and cuttings show bands of the rocks around it.
     */
    static String rockOfBed(long regionHash, int table, int bed, String main) {
        long h = mix(regionHash, bed, 4242L);
        if (((h >>> 52) & 0xFF) < 216) return main; // 85%
        return pick(h, table);
    }

    /** One stone region: its jittered centre (x, z) and a hash of its cell. */
    private static final class Region {
        double cx, cz;
        long hash;
    }

    private static Region regionAt(NoiseGenerator noise, int x, int y, int z, double wobbleX, double wobbleZ) {
        // domain warp in 3D: the region borders are smooth, rounded blobs that change slowly with depth (no vertical walls, no spikes);
        // a small fine wobble makes the border ragged over a few blocks
        // (the wobble is a function of x and z only, so a column computes it once: 3 * noise2 in x and in z)
        double wx = x + 34.0 * noise.noise3(x / 95.0f + 211.0f, y / 75.0f, z / 95.0f - 57.0f) + wobbleX;
        double wz = z + 34.0 * noise.noise3(x / 95.0f - 133.0f, y / 75.0f + 40.0f, z / 95.0f + 301.0f) + wobbleZ;
        int gx = (int) Math.floor(wx / REGION);
        int gz = (int) Math.floor(wz / REGION);
        Region best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = gx + dx, cz = gz + dz;
                long h = mix(cx, cz, 977L);
                double px = (cx + 0.5 + ((((h >>> 11) & 0xFFFF) / 65535.0) - 0.5) * 2.0 * JITTER) * REGION;
                double pz = (cz + 0.5 + ((((h >>> 27) & 0xFFFF) / 65535.0) - 0.5) * 2.0 * JITTER) * REGION;
                double d = (wx - px) * (wx - px) + (wz - pz) * (wz - pz);
                if (d < bestD) {
                    bestD = d;
                    if (best == null) best = new Region();
                    best.cx = px;
                    best.cz = pz;
                    best.hash = h;
                }
            }
        }
        return best;
    }

    /** What one column's rock is, per height. Regions are looked up per 4 blocks of height. */
    private static final class Plan {
        private final TerraBiomeSource biomes;
        private final NoiseGenerator noise;
        private final int x, z;
        private final boolean coast, arctic;
        private final double wobbleX, wobbleZ;
        private int bucket = Integer.MIN_VALUE;
        private long regionHash;
        private boolean haveRegion;
        private String mainRock;
        private int table;
        private int thickness;
        private final float fold;
        private float dip;
        private int lastBedKey = Integer.MIN_VALUE;
        private String bedRock;

        Plan(TerraBiomeSource biomes, int x, int z, int topY) {
            this.biomes = biomes;
            this.noise = biomes.getTerrainNoise();
            this.x = x;
            this.z = z;
            this.arctic = biomes.inArctic(x, z);
            this.coast = topY < 58; // sea floors and the shore: limestone, chalk, basalt
            this.wobbleX = 3.0 * noise.noise2(x / 11.0f + 5.0f, z / 11.0f - 9.0f);
            this.wobbleZ = 3.0 * noise.noise2(x / 11.0f - 41.0f, z / 11.0f + 17.0f);
            // folded strata: domes and saddles plus a ragged edge, one value per column
            this.fold = foldOffset(noise, x, z);
        }

        /** Rock id at this height, or null for vanilla stone. */
        String rock(int y) {
            int b = y >> 2;
            if (b != bucket) {
                bucket = b;
                Region r = regionAt(noise, x, b << 2, z, wobbleX, wobbleZ);
                // the region (its centre, climate and so its rock) is a function of its cell hash: same hash as the bucket before = same rock
                if (!haveRegion || r.hash != regionHash) {
                    haveRegion = true;
                    regionHash = r.hash;
                    double[] c = biomes.climateAt((int) Math.round(r.cx), (int) Math.round(r.cz));
                    int group = arctic ? ARCTIC : coast ? COAST : groupOf(c[0], c[1]);
                    table = tableOf(r.hash, group);
                    mainRock = pick(r.hash, table);
                    thickness = bedThickness(r.hash);
                    float[] dd = dipDirection(r.hash);
                    dip = dipSlope(r.hash) * (dd[0] * x + dd[1] * z);
                    lastBedKey = Integer.MIN_VALUE;
                }
            }
            // the bed this height lies in: a folded surface through the region
            float ragged = RAGGED * noise.noise3(x / 22.0f + 90.0f, y / 13.0f, z / 22.0f - 60.0f);
            int bed = (int) Math.floor((y + fold + dip + ragged) / thickness);
            if (bed != lastBedKey) {
                lastBedKey = bed;
                bedRock = rockOfBed(regionHash, table, bed, mainRock);
            }
            return bedRock;
        }
    }

    /** The rock id (null = vanilla stone) at one position, the way {@link #applyColumn} lays it; for tests. */
    static String rockAt(TerraBiomeSource biomes, int x, int y, int z, int topY) {
        return new Plan(biomes, x, z, topY).rock(y);
    }

    /**
     * Replaces the plain stone of one column between y 0 and {@code topY} with its rock layers. The one rule for the real chunks
     * ({@link #populateChunk}) and for Noviux SeedGen ({@link TerraColumns#buildColumn}), so the LODs show the same rocks.
     */
    public static void applyColumn(TerraColumns.Column col, TerraBiomeSource biomes, int x, int z, int topY) {
        applyColumn(col, biomes, x, z, 0, topY);
    }

    /** As above from {@code fromY} up only, for a caller that does not show what is deeper. */
    public static void applyColumn(TerraColumns.Column col, TerraBiomeSource biomes, int x, int z, int fromY, int topY) {
        if (stateOf("granite") == null) return; // registry not available (unit tests)
        Plan plan = null;
        for (int y = Math.max(0, fromY); y <= topY; y++) {
            if (!col.get(y).is(Blocks.STONE)) continue;
            if (plan == null) plan = new Plan(biomes, x, z, topY);
            String rock = plan.rock(y);
            if (rock == null) continue;
            BlockState state = stateOf(rock);
            if (state != null) {
                col.set(y, state);
                BlockState above = col.get(y + 1);
                BlockState fixed = matchSlab(above, state, com.ashfall.terrain.TerraCaveSlabs::slabOf);
                if (fixed != above) col.set(y + 1, fixed);
            }
        }
    }

    /**
     * {@link #applyColumn} for a caller that only shows what is open to the air: from {@code fromY} up, but under {@code skinY} only in sections of the chunk that are
     * {@code open} or lie next to one that is.
     *
     * @param minY the bottom of the first section
     */
    static void applySeen(TerraColumns.Column col, TerraBiomeSource biomes, int x, int z, int fromY, int skinY, int topY, boolean[] open, int minY) {
        if (stateOf("granite") == null) return; // registry not available (unit tests)
        Plan plan = null;
        for (int y = Math.max(0, fromY); y <= topY; y++) {
            if (y < skinY) {
                int section = y - minY >> 4;
                if (!open[section] && (section == 0 || !open[section - 1]) && (section + 1 >= open.length || !open[section + 1])) {
                    y = Math.min(skinY, minY + (section + 1 << 4)) - 1;
                    continue;
                }
            }
            if (!col.get(y).is(Blocks.STONE)) continue;
            if (plan == null) plan = new Plan(biomes, x, z, topY);
            String rock = plan.rock(y);
            if (rock == null) continue;
            BlockState state = stateOf(rock);
            if (state == null) continue;
            col.set(y, state);
            BlockState above = col.get(y + 1);
            BlockState fixed = matchSlab(above, state, com.ashfall.terrain.TerraCaveSlabs::slabOf);
            if (fixed != above) col.set(y + 1, fixed);
        }
    }

    /**
     * A slab lying on a stone block that is turned into another rock must become that rock's slab (a stone slab on granite is a dark grey tile
     * on a white block); none when the new rock has no slab. The slabs of the mountains and the Rocky Ridges are laid on the block as the surface
     * rules had it, before these layers. Returns {@code above} itself when nothing changes.
     */
    static BlockState matchSlab(BlockState above, BlockState newSupport, java.util.function.Function<net.minecraft.world.level.block.Block, net.minecraft.world.level.block.Block> slabOf) {
        if (!(above.getBlock() instanceof net.minecraft.world.level.block.SlabBlock)) return above;
        net.minecraft.world.level.block.Block stoneSlab = slabOf.apply(Blocks.STONE);
        if (stoneSlab == null || above.getBlock() != stoneSlab) return above;
        net.minecraft.world.level.block.Block wanted = slabOf.apply(newSupport.getBlock());
        if (wanted == null) return Blocks.AIR.defaultBlockState();
        if (wanted == above.getBlock()) return above;
        return wanted.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE,
                above.getValue(net.minecraft.world.level.block.SlabBlock.TYPE));
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes) {
        if (stateOf("granite") == null) return; // registry not available (unit tests)
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = minX + lx;
                int z = minZ + lz;
                int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                Plan plan = new Plan(biomes, x, z, top);
                for (int y = 0; y <= top; y++) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).is(Blocks.STONE)) continue;
                    String rock = plan.rock(y);
                    if (rock == null) continue;
                    BlockState state = stateOf(rock);
                    if (state != null) {
                        level.setBlock(pos, state, 2);
                        BlockState above = level.getBlockState(pos.above());
                        BlockState fixed = matchSlab(above, state, com.ashfall.terrain.TerraCaveSlabs::slabOf);
                        if (fixed != above) level.setBlock(pos.above(), fixed, 2);
                    }
                }
            }
        }
    }
}
