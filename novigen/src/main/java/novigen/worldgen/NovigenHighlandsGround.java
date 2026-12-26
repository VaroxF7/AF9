package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

import net.minecraftforge.registries.RegistryObject;

import novigen.NovigenRedRocks;
import novigen.util.NoiseGenerator;

/**
 * What lies and grows on the Highland Savanna ({@link NovigenHighlands}). {@link #paint} is the ground, called by {@link NovigenColumns#paintSurface}, so the
 * real chunks and Noviux SeedGen lay the same blocks. {@link #populateBoulders} and {@link #populateLife} are the grey boulders, the grass, the flowers, the
 * shrubs and the cacti of the basins; the acacias come from {@link NovigenTrees}. All of it depends on the world seed and the position alone.
 */
public final class NovigenHighlandsGround {

    private NovigenHighlandsGround() {}

    // ------------------------------------------------------------------------------------------------------------ ground

    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState WHITE = Blocks.WHITE_TERRACOTTA.defaultBlockState();
    private static final BlockState BROWN = Blocks.BROWN_TERRACOTTA.defaultBlockState();
    private static final BlockState BAND = Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState();
    private static final BlockState RED = Blocks.TERRACOTTA.defaultBlockState();

    /** Height over the sea at which the wall of a basin turns from white to brown rock. */
    private static final int ESCARPMENT_FOOT = 13;

    /** The slab of a rock, or null where the registry has none (unit tests). */
    private static BlockState slabOf(BlockState rock) {
        RegistryObject<Block> slab = rock == WHITE ? WHITE_SLAB : rock == BROWN ? BROWN_SLAB : rock == BAND ? BAND_SLAB : rock == RED ? RED_SLAB : null;
        return slab == null ? null : NovigenRedRocks.or(slab, null);
    }

    private static final RegistryObject<Block> WHITE_SLAB = NovigenRedRocks.BLOCKS.get("white_terracotta_slab");
    private static final RegistryObject<Block> BROWN_SLAB = NovigenRedRocks.BLOCKS.get("brown_terracotta_slab");
    private static final RegistryObject<Block> BAND_SLAB = NovigenRedRocks.BLOCKS.get("light_gray_terracotta_slab");
    private static final RegistryObject<Block> RED_SLAB = NovigenRedRocks.BLOCKS.get("terracotta_slab");

    /** Whether a block is one of the slabs laid here. */
    static boolean isSlab(BlockState s) {
        return s.getBlock() instanceof SlabBlock && (s == slabOf(WHITE) || s == slabOf(BROWN) || s == slabOf(BAND) || s == slabOf(RED));
    }

    /** The rock of the massifs: thick white beds with a dark seam along the foot of each, which stops only now and then, and in some beds a thin gray band. */
    private static BlockState rock(NoiseGenerator n, NovigenHighlands.Ground g, int wx, int wz, int above) {
        float q = NovigenHighlands.bed(n, above, g.dip), bed = (float) Math.floor(q);
        float up = (q - bed) * NovigenHighlands.BED;
        if (up < 1.1f && n.noise2(wx / 55.0f + 14.0f, wz / 55.0f + bed * 5.7f) > -0.3f) return BROWN;
        return up >= 6.0f && up < 7.0f && n.noise2(wx / 110.0f + bed * 7.3f, wz / 110.0f - bed * 3.1f) > 0.3f ? BAND : WHITE;
    }

    /** The steep wall of a fault: plain terracotta with dark upright slots, white where a bed breaks out. */
    private static BlockState faultRock(NoiseGenerator n, int wx, int wz, int above, int depth) {
        if (depth > 1 && n.noise2((wx + wz) / 3.1f + 12.0f, above / 6.0f + wz * 0.013f) > 0.55f) return BROWN;
        return n.noise2((wx - wz) / 9.0f - 38.0f, above / 8.0f) > 0.45f ? WHITE : RED;
    }

    /** How steep the land has to be (blocks up for each block along) to show rock on a massif and on the wall of a basin, and to show red rock along a fault. */
    private static final float ROCK = 1.1f, BASIN_ROCK = 0.7f, FAULT_ROCK = 1.7f;

    /** How steep the unrounded land is at a column, measured {@code reach} blocks to each side. */
    private static float slope(NovigenBiomeSource biomes, int wx, int wz, int reach, int seaLevel) {
        float dx = biomes.heightFAt(wx + reach, wz, seaLevel) - biomes.heightFAt(wx - reach, wz, seaLevel);
        float dz = biomes.heightFAt(wx, wz + reach, seaLevel) - biomes.heightFAt(wx, wz - reach, seaLevel);
        return (float) Math.sqrt(dx * dx + dz * dz) / (2.0f * reach);
    }

    /** Whether a column of the floor of a basin belongs to the low white kerb along the foot of its wall, which stops here and there. */
    private static boolean kerb(NovigenBiomeSource biomes, NoiseGenerator n, NovigenHighlands.Ground g, int wx, int wz, int seaLevel) {
        if (g.basin <= 9.5f || g.basin >= 14.0f || n.noise2(wx / 40.0f + 7.0f, wz / 40.0f) <= -0.25f) return false;
        float wall = Math.max(Math.max(biomes.heightFAt(wx - 6, wz, seaLevel), biomes.heightFAt(wx + 6, wz, seaLevel)),
                Math.max(biomes.heightFAt(wx, wz - 6, seaLevel), biomes.heightFAt(wx, wz + 6, seaLevel)));
        return wall > biomes.heightFAt(wx, wz, seaLevel) + 4.0f;
    }

    /**
     * Rock where the land is steep, grass where it is not, and nothing mixed block by block. The rock follows the real height of the land by half blocks, with slabs
     * of its own stone ({@link #halfStep}).
     */
    static void paint(NovigenColumns.Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, int minY) {
        NovigenHighlands.Ground g = NovigenHighlands.ground(biomes, noise, wx, wz);
        int low = Math.min(Math.min(NovigenColumns.groundHeight(biomes, wx - 1, wz, seaLevel), NovigenColumns.groundHeight(biomes, wx + 1, wz, seaLevel)),
                Math.min(NovigenColumns.groundHeight(biomes, wx, wz - 1, seaLevel), NovigenColumns.groundHeight(biomes, wx, wz + 1, seaLevel)));
        int drop = topY - low;
        float slope = slope(biomes, wx, wz, 2, seaLevel), patch = noise.noise2(wx / 34.0f + 61.0f, wz / 34.0f - 17.0f);
        float mix = 0.6f * patch + 0.6f * noise.noise2(wx / 13.0f, wz / 13.0f + 88.0f);

        boolean massif = g.in > 0.0f, floor = g.basin > NovigenHighlands.FLOOR, wall = !massif && !floor && g.basin > -2.0f;
        boolean fault = massif && g.throwUp > 0.35f && g.fault < 8.0f && slope > FAULT_ROCK;
        boolean kerb = floor && kerb(biomes, noise, g, wx, wz, seaLevel);
        boolean stone = fault || kerb || (floor ? mix < -0.05f : wall ? slope > BASIN_ROCK
                : 0.5f * (slope + slope(biomes, wx, wz, 1, seaLevel)) > ROCK + 0.15f * patch);
        BlockState top = floor && mix < 0.2f || !massif && patch < -0.85f ? COARSE : GRASS;

        // the rock reaches down past the foot of the neighbour, so no plain stone shows in a wall
        for (int y = topY; y >= Math.max(minY + 1, topY - Math.max(5, drop + 2)); y--) {
            BlockState cur = col.get(y);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            BlockState b;
            if (y == topY && !stone) b = top;
            else if (floor) b = kerb ? WHITE : RED;
            else if (fault) b = faultRock(noise, wx, wz, y - seaLevel, topY - y);
            else if (!stone && topY - y < 3) b = DIRT;
            else if (wall) b = y - seaLevel >= ESCARPMENT_FOOT ? WHITE : BROWN;
            else b = rock(noise, g, wx, wz, y - seaLevel);
            col.set(y, b);
        }
        if (!stone) return;
        int half = halfStep(biomes.heightFAt(wx, wz, seaLevel) - topY);
        BlockState slab = half == 0 ? null : slabOf(col.get(topY));
        if (slab != null && col.get(topY + 1).isAir()) col.set(half < 0 ? topY : topY + 1, slab);
    }

    /**
     * The half step on top of a column of rock: a slab on it (1) or in place of its top block (-1), whichever comes nearest to the unrounded ground, which lies
     * {@code off} above the block; 0 where the whole block does. Where it is more than three quarters of a block away, the column is the foundation of a structure
     * and stays whole.
     */
    static int halfStep(float off) {
        if (Math.abs(off) > 0.75f) return 0;
        return off > 0.25f ? 1 : off < -0.25f ? -1 : 0;
    }

    // ------------------------------------------------------------------------------------------------------------ life

    private static RandomSource random(WorldGenLevel level, ChunkPos chunk, long salt) {
        return RandomSource.create(level.getSeed() ^ (chunk.x * 341873128712L + chunk.z * 132897987541L) ^ salt);
    }

    private static boolean touches(NovigenBiomeSource biomes, ChunkPos chunk) {
        int x = chunk.getMinBlockX(), z = chunk.getMinBlockZ();
        return NovigenHighlands.is(biomes.getBiomeAtBlock(x + 8, z + 8)) || NovigenHighlands.is(biomes.getBiomeAtBlock(x + 1, z + 1)) || NovigenHighlands.is(biomes.getBiomeAtBlock(x + 14, z + 14))
                || NovigenHighlands.is(biomes.getBiomeAtBlock(x + 1, z + 14)) || NovigenHighlands.is(biomes.getBiomeAtBlock(x + 14, z + 1));
    }

    /** Side of the square a group of boulders fits into. */
    private static final int GROUP = 7;

    /**
     * Grey boulders on the grass, in nearly every second chunk: one squat square stone two or three high with up to three lower ones leaning on it, half steps between
     * them, never on a wall. Before the trees, which keep off them. A group stays inside its chunk.
     */
    public static void populateBoulders(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, int seaLevel) {
        if (!touches(biomes, chunk)) return;
        RandomSource rand = random(level, chunk, 0x424F554C44L);
        if (rand.nextFloat() >= 0.45f) return;
        int x0 = chunk.getMinBlockX() + rand.nextInt(17 - GROUP), z0 = chunk.getMinBlockZ() + rand.nextInt(17 - GROUP), mid = GROUP / 2;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x0 + mid, z0 + mid);
        if (y <= seaLevel + 1 || !NovigenHighlands.is(biomes.getBiomeAtBlock(x0 + mid, z0 + mid))) return;
        int[] tall = group(rand);
        for (int i = 0; i < tall.length; i++) {
            if (tall[i] == 0) continue;
            int x = x0 + i % GROUP, z = z0 + i / GROUP, ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (Math.abs(ground - y) > 1 || !soil(level.getBlockState(p.set(x, ground - 1, z)))) return; // on an edge or on rock: none at all
        }
        for (int i = 0; i < tall.length; i++) {
            if (tall[i] == 0) continue;
            int x = x0 + i % GROUP, z = z0 + i / GROUP, ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            level.setBlock(p.set(x, ground - 1, z), DIRT, 2);
            int top = y + tall[i] / 2;
            for (int k = ground; k < top; k++) {
                // andesite at the foot: the rock layers (NovigenRockLayers) would turn a stone lying on the ground into the rock of the region
                level.setBlock(p.set(x, k, z), k == ground ? Blocks.ANDESITE.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
            }
            if (tall[i] % 2 == 1) level.setBlock(p.set(x, Math.max(ground, top), z), (top <= ground ? Blocks.ANDESITE_SLAB : Blocks.STONE_SLAB).defaultBlockState(), 2);
        }
    }

    /** Heights of a group of boulders in half blocks, row by row, 0 where the grass stays. */
    static int[] group(RandomSource rand) {
        int[] tall = new int[GROUP * GROUP];
        int wide = 2 + rand.nextInt(2), deep = 2 + rand.nextInt(2), high = 2 * (2 + rand.nextInt(2)), at = 2;
        fill(tall, at, at, wide, deep, high);
        for (int k = rand.nextInt(4); k > 0; k--) {
            int side = rand.nextInt(4), shift = rand.nextInt(2);
            int x = side == 0 ? at - 2 : side == 1 ? at + wide : at + shift, z = side == 2 ? at - 2 : side == 3 ? at + deep : at + shift;
            fill(tall, x, z, 2, 2, 2 + rand.nextInt(high - 3));
        }
        return tall;
    }

    private static void fill(int[] tall, int x0, int z0, int wide, int deep, int high) {
        for (int z = z0; z < Math.min(GROUP, z0 + deep); z++) {
            for (int x = x0; x < Math.min(GROUP, x0 + wide); x++) tall[z * GROUP + x] = Math.max(tall[z * GROUP + x], high);
        }
    }

    private static boolean soil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.DIRT);
    }

    /** Grass, white flowers and shrubs on the plateau, the apron and every ledge; cacti, dead bushes and more shrubs in the basins. */
    public static void populateLife(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, int seaLevel) {
        if (!touches(biomes, chunk)) return;
        RandomSource rand = random(level, chunk, 0x4752415353L);
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();

        boolean basin = basinAt(level, biomes, noise, chunk, p);
        if (basin) {
            for (int i = 0; i < 3; i++) cactus(level, biomes, noise, minX + 1 + rand.nextInt(14), minZ + 1 + rand.nextInt(14), 2 + rand.nextInt(3), p);
        }
        for (int i = basin ? 12 : 6; i > 0; i--) {
            int x = minX + 2 + rand.nextInt(12), z = minZ + 2 + rand.nextInt(12);
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            BlockState ground = level.getBlockState(p.set(x, y - 1, z));
            if (y <= seaLevel + 1 || !NovigenHighlands.is(biome) || !soil(ground) || !level.getBlockState(p.set(x, y, z)).isAir()) continue;
            if (NovigenDynamicTrees.isAvailable()) {
                double[] climate = biomes.climateAt(x, z);
                NovigenDynamicTrees.tryPlaceBush(level, chunk, biome, x, y, z, ground, (float) climate[0], (float) climate[1], rand);
            }
        }

        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                float roll = rand.nextFloat(), kind = rand.nextFloat();
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                if (y <= seaLevel + 1 || !level.getBlockState(p.set(x, y, z)).isAir() || !NovigenHighlands.is(biomes.getBiomeAtBlock(x, z))) continue;
                BlockState ground = level.getBlockState(p.set(x, y - 1, z));
                p.set(x, y, z);
                if (ground.is(Blocks.GRASS_BLOCK)) {
                    float thick = 0.56f + 0.26f * noise.noise2(x / 13.0f + 3.0f, z / 13.0f - 71.0f);
                    if (roll > thick) continue;
                    // white flowers in drifts
                    float drift = noise.noise2(x / 27.0f - 211.0f, z / 27.0f + 38.0f);
                    if (kind < (drift > 0.25f ? 0.13f : 0.02f)) {
                        level.setBlock(p, (kind * 1000.0f % 3.0f < 1.0f ? Blocks.OXEYE_DAISY : Blocks.AZURE_BLUET).defaultBlockState(), 2);
                    } else if (kind > 0.74f && level.getBlockState(p.set(x, y + 1, z)).isAir()) {
                        BlockState tall = Blocks.TALL_GRASS.defaultBlockState();
                        level.setBlock(p.set(x, y, z), tall, 2);
                        level.setBlock(p.set(x, y + 1, z), tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
                    } else {
                        level.setBlock(p.set(x, y, z), Blocks.GRASS.defaultBlockState(), 2);
                    }
                } else if (ground.is(Blocks.COARSE_DIRT) && roll < 0.24f) {
                    level.setBlock(p, (kind < 0.7f ? Blocks.GRASS : Blocks.DEAD_BUSH).defaultBlockState(), 2);
                } else if (ground.is(Blocks.TERRACOTTA) && roll < 0.05f) {
                    level.setBlock(p, Blocks.DEAD_BUSH.defaultBlockState(), 2);
                }
            }
        }
    }

    private static boolean basinAt(WorldGenLevel level, NovigenBiomeSource biomes, NoiseGenerator noise, ChunkPos chunk, BlockPos.MutableBlockPos p) {
        int x = chunk.getMinBlockX() + 8, z = chunk.getMinBlockZ() + 8;
        return NovigenHighlands.is(biomes.getBiomeAtBlock(x, z)) && NovigenHighlands.ground(biomes, noise, x, z).basin > NovigenHighlands.FLOOR;
    }

    /** A column of cactus on a spot of red sand on the floor of a basin, where nothing solid stands beside it. */
    private static void cactus(WorldGenLevel level, NovigenBiomeSource biomes, NoiseGenerator noise, int x, int z, int tall, BlockPos.MutableBlockPos p) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        BlockState ground = level.getBlockState(p.set(x, y - 1, z));
        if (!(ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.TERRACOTTA)) || !NovigenHighlands.is(biomes.getBiomeAtBlock(x, z))) return;
        if (NovigenHighlands.ground(biomes, noise, x, z).basin <= NovigenHighlands.FLOOR) return;
        BlockState cactus = Blocks.CACTUS.defaultBlockState();
        level.setBlock(p, Blocks.RED_SAND.defaultBlockState(), 2);
        for (int k = 0; k < tall; k++) {
            p.set(x, y + k, z);
            if (!level.getBlockState(p).isAir() || !cactus.canSurvive(level, p)) {
                if (k == 0) level.setBlock(p.set(x, y - 1, z), ground, 2);
                return;
            }
            level.setBlock(p, cactus, 2);
        }
    }
}
