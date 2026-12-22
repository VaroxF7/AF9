package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.NovigenRocks;
import novigen.util.NoiseGenerator;

/**
 * Stone regions (own algorithm; the rock blocks and textures come from TFC, EUPL-1.2): the stone layer is split into regions of about
 * 16x16 chunks, each with one main stone picked from the climate of the region's centre (desert, temperate, cold, coast), see
 * docs/novigen-stone-regions.md. Region borders are smooth rounded blobs. Runs AFTER the biome decoration, so GregTechCEu's ore veins (which target plain stone)
 * are already in place and keep working: only plain stone above y 0 is replaced, ore blocks, deepslate, dirt and caves stay.
 * About one layer in five stays vanilla stone.
 */
public final class NovigenRockLayers {

    private NovigenRockLayers() {}

    private static long mix(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return h;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, BlockState> STATES = new java.util.concurrent.ConcurrentHashMap<>();

    private static BlockState stateOf(String rock) {
        BlockState st = STATES.get(rock);
        if (st == null) {
            st = NovigenRocks.raw(rock);
            if (st != null) STATES.put(rock, st);
        }
        return st;
    }

    // ---- stone regions: one main stone per region of about 16x16 chunks, chosen by the climate at the region's centre
    /** Region size in blocks (16 chunks). */
    static final int REGION = 256;
    private static final float JITTER = 0.34f; // region centres move this far (in regions) from the grid, so the blobs are not squares

    /** Climate groups: index into {@link #TABLES}. */
    static final int TEMPERATE = 0, COLD = 1, DESERT = 2, COAST = 3;

    /** Rock and weight pairs per climate group; a null rock is vanilla stone. See docs/novigen-stone-regions.md. */
    private static final String[][] TABLE_ROCKS = {
        {null, "granite", "gabbro", "andesite", "shale", "dolomite", "rhyolite", "chalk", "quartzite", "phyllite", "schist", "gneiss", "marble", "diorite", "slate"},
        {"marble", null, "shale", "dolomite", "granite", "rhyolite", "diorite", "gneiss", "slate", "quartzite", "basalt"},
        {"claystone", "conglomerate", "limestone", "chert", "chalk", "dolomite", "basalt", "rhyolite", "quartzite"},
        {"limestone", "chalk", "basalt", null, "claystone", "dacite", "conglomerate"},
    };
    private static final int[][] TABLE_WEIGHTS = {
        {3, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 1, 1, 1, 1},
        {3, 3, 3, 3, 3, 2, 2, 2, 1, 1, 1},
        {3, 3, 3, 2, 2, 2, 1, 1, 1},
        {3, 3, 3, 2, 2, 1, 1},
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
        if (group == COAST) return COAST;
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

    // ---- strata: inside a region the stone is laid in thick beds that are folded into domes and cut by dikes, not one block of one stone
    /** Bed thickness in blocks, by region: 7 to 16. */
    static int bedThickness(long hash) {
        return 7 + (int) ((hash >>> 20 & 0xFFFF) % 10);
    }

    /** Dike spacing in blocks, by region: 34 to 52 (one thin vein of quartzite every this many blocks, across the beds). */
    static int dikeSpacing(long hash) {
        return 34 + (int) ((hash >>> 24 & 0xFFFF) % 19);
    }

    /** Dike direction (unit vector in x, z) for a region, taken from its hash. */
    static float[] dikeDirection(long hash) {
        double angle = ((hash >>> 32) & 0xFFFF) / 65536.0 * Math.PI * 2.0;
        return new float[] {(float) Math.cos(angle), (float) Math.sin(angle)};
    }

    /** Half-width of a dike in blocks (full width about 3). */
    static final float DIKE_HALF_WIDTH = 1.6f;
    /** Height of the folds (domes) in blocks. */
    static final float DOME_HEIGHT = 26.0f;

    /**
     * The folded bed surface: a dome/saddle pattern (cos x * cos z, with a bent phase and a seed-dependent shift), so the bands curve over
     * peaks and ridges instead of running flat, plus a broad and a fine ragged wobble. Function of x and z only (one value per column).
     */
    static float foldOffset(NoiseGenerator noise, int x, int z) {
        double phase = 2.5 * noise.noise2(x / 230.0f + 17.0f, z / 230.0f - 31.0f);
        double dome = DOME_HEIGHT * Math.cos(x / 52.0 + 1.2 * Math.sin(z / 80.0) + phase) * Math.cos(z / 64.0 + 0.7 - phase);
        return (float) dome + 6.0f * noise.noise2(x / 30.0f + 311.0f, z / 30.0f - 113.0f) + 1.2f * noise.noise2(x / 7.0f - 29.0f, z / 7.0f + 43.0f);
    }

    /**
     * The rock of bed number {@code bed} of a region: the region's main rock for more than half of the beds, the others a weighted pick from the
     * same climate table, so a region is dominated by its stone but cliffs and cuttings show bands of the rocks around it.
     */
    static String rockOfBed(long regionHash, int table, int bed, String main) {
        long h = mix(regionHash, bed, 4242L);
        if (((h >>> 52) & 0xFF) < 140) return main; // 55%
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
        private final NovigenBiomeSource biomes;
        private final NoiseGenerator noise;
        private final int x, z;
        private final boolean coast;
        private final double wobbleX, wobbleZ;
        private int bucket = Integer.MIN_VALUE;
        private long regionHash;
        private boolean haveRegion;
        private String mainRock;
        private int table;
        private int thickness;
        private final float fold;
        private float dikeSpacing, dikeX, dikeZ, dikeBase;
        private boolean dikeMask;
        private String dikeRock;
        private int lastBedKey = Integer.MIN_VALUE;
        private String bedRock;

        Plan(NovigenBiomeSource biomes, int x, int z, int topY) {
            this.biomes = biomes;
            this.noise = biomes.getTerrainNoise();
            this.x = x;
            this.z = z;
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
                    int group = coast ? COAST : groupOf(c[0], c[1]);
                    table = tableOf(r.hash, group);
                    mainRock = pick(r.hash, table);
                    thickness = bedThickness(r.hash);
                    dikeSpacing = dikeSpacing(r.hash);
                    float[] dd = dikeDirection(r.hash);
                    dikeX = dd[0];
                    dikeZ = dd[1];
                    // the dike planes lean (0.35 blocks of height per block) so they cut across the beds; a little wobble keeps them ragged
                    dikeBase = dikeX * x + dikeZ * z + 4.0f * noise.noise2(x / 25.0f + 71.0f, z / 25.0f - 19.0f);
                    dikeRock = "quartzite";
                    lastBedKey = Integer.MIN_VALUE;
                }
                // dikes only exist in some places (a slow noise): the others are plain strata
                dikeMask = noise.noise3(x / 70.0f, (b << 2) / 70.0f, z / 70.0f) > -0.2f;
            }
            if (dikeMask) {
                float d = (dikeBase + 0.35f * y) / dikeSpacing;
                if (Math.abs(d - Math.round(d)) * dikeSpacing < DIKE_HALF_WIDTH) return dikeRock;
            }
            // the bed this height lies in: a folded surface through the region
            int bed = (int) Math.floor((y + fold) / thickness);
            if (bed != lastBedKey) {
                lastBedKey = bed;
                bedRock = rockOfBed(regionHash, table, bed, mainRock);
            }
            return bedRock;
        }
    }

    /** The rock id (null = vanilla stone) at one position, the way {@link #applyColumn} lays it; for tests. */
    static String rockAt(NovigenBiomeSource biomes, int x, int y, int z, int topY) {
        return new Plan(biomes, x, z, topY).rock(y);
    }

    /**
     * Replaces the plain stone of one column between y 0 and {@code topY} with its rock layers. The one rule for the real chunks
     * ({@link #populateChunk}) and for Noviux SeedGen ({@link NovigenColumns#buildColumn}), so the LODs show the same rocks.
     */
    public static void applyColumn(NovigenColumns.Column col, NovigenBiomeSource biomes, int x, int z, int topY) {
        applyColumn(col, biomes, x, z, 0, topY);
    }

    /** As above from {@code fromY} up only, for a caller that does not show what is deeper. */
    public static void applyColumn(NovigenColumns.Column col, NovigenBiomeSource biomes, int x, int z, int fromY, int topY) {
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
                BlockState fixed = matchSlab(above, state, novigen.NovigenCaveSlabs::slabOf);
                if (fixed != above) col.set(y + 1, fixed);
            }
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

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes) {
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
                        BlockState fixed = matchSlab(above, state, novigen.NovigenCaveSlabs::slabOf);
                        if (fixed != above) level.setBlock(pos.above(), fixed, 2);
                    }
                }
            }
        }
    }
}
