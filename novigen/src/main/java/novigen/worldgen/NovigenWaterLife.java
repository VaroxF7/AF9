package novigen.worldgen;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.NovigenBlocks;
import novigen.NovigenRocks;
import novigen.block.CattailBlock;
import novigen.util.NoiseGenerator;

/**
 * Makes ponds, lakes and rivers feel alive (inspired by how Conquest and BOP dress their waters; own code): lily pad meadows,
 * seagrass, eelgrass and cattail stands in the shallows, a muddy or mossy bed instead of bare gravel, and on the banks the
 * bare grey stone and gravel edge is softened into mud, grass and moss with clusters of tall grass, ferns, reeds, small
 * bushes, flowers and the odd fallen log. Everything is clustered with drift noise, never evenly spread. Works off the
 * heightmaps, so it does not depend on how a river or pond was carved. Server side only.
 */
public final class NovigenWaterLife {

    private NovigenWaterLife() {}

    private static final int PAD = 3;
    private static Set<Block> rockBlocks;

    private static synchronized Set<Block> rocks() {
        if (rockBlocks == null) {
            Set<Block> set = new HashSet<>();
            try {
                NovigenRocks.BLOCKS.values().forEach(ro -> set.add(ro.get()));
            } catch (RuntimeException | LinkageError e) {
                return set; // registry not available (unit tests): try again later
            }
            rockBlocks = set;
        }
        return rockBlocks;
    }

    private static boolean has(String path, String... words) {
        for (String w : words) if (path.contains(w)) return true;
        return false;
    }

    private static boolean bareEdge(BlockState g) {
        return g.is(Blocks.GRAVEL) || g.is(Blocks.COBBLESTONE) || g.is(BlockTags.BASE_STONE_OVERWORLD) || rocks().contains(g.getBlock());
    }

    private static boolean soil(BlockState g) {
        return g.is(Blocks.GRASS_BLOCK) || g.is(Blocks.DIRT) || g.is(Blocks.MUD) || g.is(Blocks.MOSS_BLOCK) || g.is(Blocks.PODZOL)
                || g.is(Blocks.COARSE_DIRT) || g.is(Blocks.ROOTED_DIRT);
    }

    private static float drift(NoiseGenerator noise, int x, int z, float scale, float off) {
        return noise.noise2(x / scale + off, z / scale - off) + noise.noise2(x / (scale * 0.35f) - off, z / (scale * 0.35f) + off) * 0.3f;
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (NovigenBlocks.state(NovigenBlocks.EELGRASS) == null) return; // registry not available (unit tests)
        NoiseGenerator noise = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int n = 16 + 2 * PAD;
        int[][] top = new int[n][n];
        boolean[][] water = new boolean[n][n];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean anyWater = false;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                int x = minX - PAD + i;
                int z = minZ - PAD + j;
                int t = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                top[i][j] = t;
                p.set(x, t, z);
                boolean w = level.getBlockState(p).is(Blocks.WATER);
                water[i][j] = w;
                if (w && i >= PAD && j >= PAD && i < PAD + 16 && j < PAD + 16) anyWater = true;
            }
        }
        boolean nearWater = anyWater;
        if (!nearWater) {
            // a bank column can sit up to PAD outside the chunk edge
            outer:
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) if (water[i][j]) { nearWater = true; break outer; }
        }
        if (!nearWater) return;

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int i = lx + PAD;
                int j = lz + PAD;
                int x = minX + lx;
                int z = minZ + lz;
                if (biomes.springsReach(x, z, 1, 1, seaLevel)) continue; // too hot for pond plants, and its shore has bands of its own
                if (water[i][j]) water(level, noise, biomes, x, z, top[i][j], water, i, j, rand, p, seaLevel);
                else bank(level, noise, biomes, x, z, top[i][j], water, top, i, j, rand, p, minX, minZ, seaLevel);
            }
        }
    }

    private static boolean freshOk(Holder<Biome> biome, double temp) {
        String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        // rocky_ridges: its water is the sea along a skerry coast, not a pond (no mud beds, lily pads or softened banks on its granite)
        return temp > -0.1 && !has(path, "ocean", "beach", "rocky_ridges", "basalt_coast", "frozen", "ice", "snow", "glacier", "desert", "badlands", "mesa", "peak", "volcan", "wasteland", "cave");
    }

    // ------------------------------------------------------------------ shared rules (real chunks and SeedGen)

    /** Water of ponds, lakes and rivers is the sea-level fill: a column is water when its ground is under the sea level. */
    private static boolean waterColumn(NovigenBiomeSource biomes, int wx, int wz, int seaLevel, int minY, int maxY) {
        return NovigenColumns.clampSurface(NovigenColumns.rawHeight(biomes, wx, wz, seaLevel), minY, maxY) < seaLevel;
    }

    /** How many blocks (1..3) the nearest water is from this land column, 0 when none: the same answer in the world and in SeedGen. */
    public static int bankRadius(NovigenBiomeSource biomes, int wx, int wz, int groundY, int seaLevel, int minY, int maxY) {
        if (groundY < seaLevel || groundY > seaLevel + 3) return 0;
        for (int r = 1; r <= PAD; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    if (waterColumn(biomes, wx + dx, wz + dz, seaLevel, minY, maxY)) return r;
                }
            }
        }
        return 0;
    }

    /**
     * Beds this rule decides: bare stone and gravel, and also the sand, clay and mud that vanilla's disk features (clay, gravel and sand patches, which run
     * after the surface rules) leave in shallow water. Deciding them all makes the final bed a function of the column alone, so the real chunks and SeedGen
     * end up with the same block whatever the disks did.
     */
    private static boolean softBed(BlockState bed) {
        return bareEdge(bed) || bed.is(Blocks.SAND) || bed.is(Blocks.CLAY) || bed.is(Blocks.MUD);
    }

    /** The block the bed of shallow fresh water becomes (mud, clay, sand or gravel by the wide drift noise), or null to leave it (not a bed this rule decides, deep or salt water). */
    public static BlockState softenBed(NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int surfaceY, int seaLevel, BlockState bed) {
        int depth = seaLevel - surfaceY;
        if (depth < 1 || depth > 3 || !softBed(bed)) return null;
        if (!freshOk(biome, biomes.climateAt(wx, wz)[0])) return null;
        float f = drift(biomes.getTerrainNoise(), wx, wz, 17.0f, 410.0f);
        if (f > 0.15f) return (f > 0.55f ? Blocks.CLAY : Blocks.MUD).defaultBlockState();
        if (f > -0.25f) return Blocks.SAND.defaultBlockState();
        return Blocks.GRAVEL.defaultBlockState();
    }

    /** The block a bare stone or gravel bank edge becomes (mud at the water, grass, moss and podzol further out), or null. */
    public static BlockState softenBank(NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int groundY, int radius, BlockState g) {
        if (radius == 0 || !bareEdge(g)) return null;
        if (!freshOk(biome, biomes.climateAt(wx, wz)[0])) return null;
        float f = drift(biomes.getTerrainNoise(), wx, wz, 12.0f, 90.0f);
        if (radius == 1) return f > 0.2f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.MUD.defaultBlockState();
        if (f > 0.35f) return Blocks.MOSS_BLOCK.defaultBlockState();
        if (f > -0.2f) return Blocks.GRASS_BLOCK.defaultBlockState();
        long h = (wx * 0x9E3779B97F4A7C15L) ^ (wz * 0xC2B2AE3D27D4EB4FL);
        return ((h >>> 40) % 3 == 0) ? Blocks.PODZOL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
    }

    /** The SeedGen side of the pass: softens the bed or the bank of this column with exactly the rules the real chunks use. */
    public static void applyEdges(NovigenColumns.Column col, NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int surfaceY,
            int seaLevel, int minY, int maxY) {
        if (surfaceY > seaLevel + 3 || surfaceY < seaLevel - 3 || biomes.onOwnLand(wx, wz)) return;
        if (surfaceY < seaLevel) {
            if (seaLevel - surfaceY > 3) return;
            BlockState repl = softenBed(biomes, biome, wx, wz, surfaceY, seaLevel, col.get(surfaceY));
            if (repl != null) col.set(surfaceY, repl);
        } else if (surfaceY <= seaLevel + 3) {
            BlockState g = col.get(surfaceY);
            if (!bareEdge(g)) return;
            BlockState repl = softenBank(biomes, biome, wx, wz, surfaceY, bankRadius(biomes, wx, wz, surfaceY, seaLevel, minY, maxY), g);
            if (repl != null) {
                col.set(surfaceY, repl);
                // a Rocky Ridges slab lip on the edge of a pond in the next biome: a rock slab on mud or grass looks wrong, so it goes
                if (NovigenRockyRidges.isLipSlab(col.get(surfaceY + 1))) col.set(surfaceY + 1, Blocks.AIR.defaultBlockState());
            }
        }
    }

    // ------------------------------------------------------------------ water

    private static void water(WorldGenLevel level, NoiseGenerator noise, NovigenBiomeSource biomes, int x, int z, int topY,
            boolean[][] water, int i, int j, RandomSource rand, BlockPos.MutableBlockPos p, int seaLevel) {
        int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z); // first free block over the ground
        int depth = topY - floor + 1;
        if (depth < 1 || depth > 6) return;
        double[] climate = biomes.climateAt(x, z);
        Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
        if (!freshOk(biome, climate[0])) return;
        String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        float wet = has(path, "swamp", "marsh", "bog", "fen", "mangrove", "wetland") ? 0.35f : 0.0f;

        // the bed: bare gravel and stone becomes mud, clay and sand patches in the shallows (shared rule, also in SeedGen)
        p.set(x, floor - 1, z);
        BlockState bed = level.getBlockState(p);
        if (topY == seaLevel) {
            BlockState soft = softenBed(biomes, biome, x, z, floor - 1, seaLevel, bed);
            if (soft != null) {
                level.setBlock(p, soft, 2);
                bed = soft;
            }
        }

        // floating plants in small natural groups (patches), only where the wide drift allows them and only in slack
        // water: ponds, lakes, dead arms and run-off bays. A flowing river channel gets none.
        if (depth <= 4) {
            float lily = drift(noise, x, z, 23.0f, 830.0f) + wet;
            if (lily > -0.15f) {
                int[] kind = new int[1];
                float dens = LilyPatches.density(x, z, 0x1D1F7A11L, kind);
                if (dens > 0.0f && slackWater(biomes, noise, x, z) > 0.0f) {
                    boolean done = topY == seaLevel && NovigenSeaLife.byTheSea(biomes, x, z); // salt water: no pond plants, sargassum where some drifts
                    float weed = done ? NovigenSeaLife.weedAt(biomes, x, z, seaLevel) : 0.0f;
                    if (weed > 0.0f) NovigenSeaLife.weed(level, p.set(x, topY, z), weed);
                    if (kind[0] == LilyPatches.KIND_LILY && (x & 1) == 0 && (z & 1) == 0 && rand.nextFloat() < dens * 0.8f) {
                        done = hugePad(level, biomes, noise, water, i, j, x, z, topY, p);
                    }
                    if (!done && rand.nextFloat() < (kind[0] == LilyPatches.KIND_LILY ? dens * 0.2f : Math.min(1.0f, dens * 3.0f))) {
                        p.set(x, topY + 1, z);
                        if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).is(Blocks.WATER)) {
                            level.setBlock(p, floating(kind[0], rand), 2);
                        }
                    }
                }
            }
        }

        // the bed plants
        boolean okBed = bed.is(Blocks.SAND) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.DIRT) || bed.is(Blocks.CLAY) || bed.is(Blocks.MUD)
                || bed.is(Blocks.GRASS_BLOCK) || bed.is(Blocks.COARSE_DIRT);
        p.set(x, floor, z);
        if (okBed && level.getBlockState(p).is(Blocks.WATER)) {
            float f = drift(noise, x, z, 15.0f, 1210.0f) + wet * 0.5f;
            if (f > -0.05f && rand.nextFloat() < Math.min(0.7f, 0.2f + (f + 0.05f) * 0.7f)) {
                BlockPos up = p.above();
                boolean upWater = level.getBlockState(up).is(Blocks.WATER);
                float r = rand.nextFloat();
                boolean shore = shoreNear(water, i, j, 2);
                if (shore && depth <= 2 && !upWater && level.getBlockState(up).isAir() && r < 0.35f) {
                    cattail(level, p.immutable(), upWater, level.getBlockState(up).isAir());
                } else if (r < 0.5f) {
                    level.setBlock(p, Blocks.SEAGRASS.defaultBlockState(), 2);
                } else if (r < 0.7f) {
                    level.setBlock(p, NovigenBlocks.EELGRASS.get().defaultBlockState(), 2);
                } else if (r < 0.82f || !upWater) {
                    level.setBlock(p, NovigenBlocks.SEA_LETTUCE.get().defaultBlockState(), 2);
                } else if (r < 0.92f) {
                    BlockState tall = Blocks.TALL_SEAGRASS.defaultBlockState();
                    level.setBlock(p, tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 2);
                    level.setBlock(up, tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
                } else {
                    BlockState tall = NovigenBlocks.TALL_EELGRASS.get().defaultBlockState();
                    level.setBlock(p, tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 2);
                    level.setBlock(up, tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
                }
            }
        }
    }

    // BOP's huge lily pad is a 2x2 block made of four quarters (see biomesoplenty HugeLilyPadBlock). It is looked up by id,
    // nothing of BOP is copied: its model, texture and licence stay with the mod itself.
    private static Block hugePadBlock;
    private static boolean hugePadChecked;

    private static synchronized Block hugePad() {
        if (!hugePadChecked) {
            try {
                net.minecraft.resources.ResourceLocation id = new net.minecraft.resources.ResourceLocation("biomesoplenty", "huge_lily_pad");
                if (net.minecraftforge.registries.ForgeRegistries.BLOCKS.containsKey(id)) {
                    hugePadBlock = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(id);
                }
                hugePadChecked = true;
            } catch (RuntimeException | LinkageError e) {
                return null; // registry not available (unit tests): try again later
            }
        }
        return hugePadBlock;
    }

    private static BlockState hugePadState(Block block, String quarter) {
        BlockState s = block.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, net.minecraft.core.Direction.NORTH);
        net.minecraft.world.level.block.state.properties.Property<?> prop = block.getStateDefinition().getProperty("quarter");
        return prop == null ? s : withValue(s, prop, quarter);
    }

    private static <T extends Comparable<T>> BlockState withValue(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> prop, String name) {
        return prop.getValue(name).map(v -> s.setValue(prop, v)).orElse(s);
    }

    /** Places one huge lily pad on the 2x2 columns (x..x+1, z..z+1) when all four are open water at the same level. */
    private static boolean hugePad(WorldGenLevel level, NovigenBiomeSource biomes, NoiseGenerator noise, boolean[][] water, int i, int j,
            int x, int z, int topY, BlockPos.MutableBlockPos p) {
        Block block = hugePad();
        if (block == null) return false;
        for (int a = 0; a < 2; a++) {
            for (int b = 0; b < 2; b++) {
                if (!water[i + a][j + b]) return false;
                if (a + b > 0 && slackWater(biomes, noise, x + a, z + b) <= 0.0f) return false;
                p.set(x + a, topY, z + b);
                if (!level.getBlockState(p).is(Blocks.WATER)) return false;
                p.set(x + a, topY + 1, z + b);
                if (!level.getBlockState(p).isAir()) return false;
                int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + a, z + b);
                int d = topY - floor + 1;
                if (d < 1 || d > 4) return false;
            }
        }
        // facing north: south_west is the anchor, north_west is one block north, then east
        level.setBlock(p.set(x, topY + 1, z + 1), hugePadState(block, "south_west"), 2);
        level.setBlock(p.set(x, topY + 1, z), hugePadState(block, "north_west"), 2);
        level.setBlock(p.set(x + 1, topY + 1, z), hugePadState(block, "north_east"), 2);
        level.setBlock(p.set(x + 1, topY + 1, z + 1), hugePadState(block, "south_east"), 2);
        return true;
    }

    /**
     * 0..1: how still the water is here. Ponds, lakes and other water that is not part of a river channel are fully slack;
     * inside a river channel only the sheltered margin counts (pools, dead arms and run-off bays), never the flowing
     * middle. Pure function of position, so every chunk agrees.
     */
    public static float slackWater(NovigenBiomeSource biomes, NoiseGenerator noise, int x, int z) {
        float edgeT = NovigenRivers.at(noise, biomes.getContinents(), x, z).edgeT();
        if (edgeT >= 1.0f) return 1.0f; // not a river channel at all: pond, lake or wide bay
        if (edgeT < 0.6f) return 0.0f; // the flowing middle
        float bay = drift(noise, x, z, 34.0f, 1710.0f) + NovigenTerrain.riverPool(noise, x, z) * 0.6f;
        if (bay < 0.15f) return 0.0f; // straight reach: the current runs bank to bank
        return Math.min(1.0f, (edgeT - 0.6f) * 2.5f);
    }

    private static BlockState floating(int kind, RandomSource rand) {
        BlockState water = NovigenBlocks.state(NovigenBlocks.WATER_LILY);
        BlockState duck = NovigenBlocks.state(NovigenBlocks.DUCKWEED);
        float r = rand.nextFloat();
        if (water == null || duck == null) return Blocks.LILY_PAD.defaultBlockState();
        switch (kind) {
            case LilyPatches.KIND_FLOWER:
                return r < 0.7f ? water : Blocks.LILY_PAD.defaultBlockState();
            case LilyPatches.KIND_DUCKWEED:
                return r < 0.85f ? duck : Blocks.LILY_PAD.defaultBlockState();
            default:
                return r < 0.15f ? water : Blocks.LILY_PAD.defaultBlockState();
        }
    }

    private static void cattail(WorldGenLevel level, BlockPos pos, boolean upWater, boolean upAir) {
        if (!upAir) return; // the top half must stand in air
        BlockState c = NovigenBlocks.CATTAIL.get().defaultBlockState();
        level.setBlock(pos, c.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER).setValue(CattailBlock.WATERLOGGED, true), 2);
        level.setBlock(pos.above(), c.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER).setValue(CattailBlock.WATERLOGGED, upWater), 2);
    }

    private static boolean shoreNear(boolean[][] water, int i, int j, int r) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int a = i + dx;
                int b = j + dz;
                if (a >= 0 && b >= 0 && a < water.length && b < water.length && !water[a][b]) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ banks

    private static void bank(WorldGenLevel level, NoiseGenerator noise, NovigenBiomeSource biomes, int x, int z, int groundY,
            boolean[][] water, int[][] top, int i, int j, RandomSource rand, BlockPos.MutableBlockPos p, int minX, int minZ, int seaLevel) {
        p.set(x, groundY, z);
        BlockState g = level.getBlockState(p);
        if (!(bareEdge(g) || soil(g) || g.is(Blocks.SAND))) return;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int r = bankRadius(biomes, x, z, groundY, seaLevel, minY, maxY);
        if (r == 0) return;
        p.set(x, groundY + 1, z);
        if (!level.getBlockState(p).isAir()) return;
        double[] climate = biomes.climateAt(x, z);
        Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
        if (!freshOk(biome, climate[0])) return;
        float temp = (float) climate[0];
        float rain = (float) climate[1];
        String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");

        // soften the bare edge: mud at the water, grass and moss further out (shared rule, also in SeedGen)
        BlockState soft = softenBank(biomes, biome, x, z, groundY, r, g);
        if (soft != null) {
            p.set(x, groundY, z);
            level.setBlock(p, soft, 2);
            g = soft;
        }

        // clustered foliage
        float f = drift(noise, x, z, 11.0f, 1700.0f);
        float chance = Math.max(0.08f, Math.min(0.8f, 0.3f + f * 0.5f + (rain > 0.5f ? 0.1f : 0.0f)));
        if (rand.nextFloat() > chance) {
            if (rand.nextInt(900) == 0) fallenLog(level, noise, x, z, groundY, rand, p, minX, minZ, temp, path);
            return;
        }
        BlockPos above = new BlockPos(x, groundY + 1, z);
        float k = rand.nextFloat();
        if (r == 1) {
            if (k < 0.3f && g.is(Blocks.MUD) | g.is(Blocks.GRASS_BLOCK) | g.is(Blocks.DIRT) | g.is(Blocks.COARSE_DIRT)) {
                tall(level, above, NovigenBlocks.CATTAIL.get());
            } else if (k < 0.7f) {
                tall(level, above, Blocks.TALL_GRASS);
            } else if (k < 0.85f) {
                single(level, above, Blocks.FERN);
            } else {
                single(level, above, NovigenBlocks.SEDGE.get());
            }
        } else if (r == 2) {
            if (k < 0.4f) tall(level, above, Blocks.TALL_GRASS);
            else if (k < 0.55f) single(level, above, Blocks.FERN);
            else if (k < 0.7f && rain > 0.45f) tall(level, above, Blocks.LARGE_FERN);
            else if (k < 0.82f) single(level, above, NovigenBlocks.SEDGE.get());
            else if (k < 0.92f) single(level, above, Blocks.GRASS);
            else single(level, above, k < 0.96f ? Blocks.BLUE_ORCHID : Blocks.AZURE_BLUET);
        } else {
            if (k < 0.3f) bush(level, above, temp, rain, rand, minX, minZ, biome, g);
            else if (k < 0.5f) tall(level, above, Blocks.TALL_GRASS);
            else if (k < 0.68f) single(level, above, Blocks.FERN);
            else if (k < 0.8f) single(level, above, Blocks.MOSS_CARPET);
            else single(level, above, Blocks.GRASS);
        }
    }

    private static void single(WorldGenLevel level, BlockPos pos, Block plant) {
        BlockState s = plant.defaultBlockState();
        if (level.getBlockState(pos).isAir() && s.canSurvive(level, pos)) level.setBlock(pos, s, 2);
    }

    private static void tall(WorldGenLevel level, BlockPos pos, Block plant) {
        BlockState s = plant.defaultBlockState();
        if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir() || !s.canSurvive(level, pos)) return;
        level.setBlock(pos, s.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 2);
        level.setBlock(pos.above(), s.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
    }

    /**
     * A small bush: a Dynamic Trees bush where the mod is installed (nothing when one does not fit: a leaf block with no branch under it
     * reads as a stray leaf), else one or two leaf blocks (persistent), sometimes with a few more beside it, inside this chunk only.
     */
    private static void bush(WorldGenLevel level, BlockPos pos, float temp, float rain, RandomSource rand, int minX, int minZ,
            Holder<Biome> biome, BlockState ground) {
        if (NovigenDynamicTrees.isAvailable()) {
            NovigenDynamicTrees.tryPlaceBush(level, new ChunkPos(minX >> 4, minZ >> 4), biome, pos.getX(), pos.getY(), pos.getZ(), ground, temp, rain, rand);
            return;
        }
        Block leaves = temp < 0.25f ? Blocks.SPRUCE_LEAVES : (temp > 0.8f && rain > 0.7f ? Blocks.JUNGLE_LEAVES : Blocks.OAK_LEAVES);
        BlockState l = leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        int[][] offs = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] o : offs) {
            if (o[0] != 0 || o[1] != 0) if (rand.nextInt(3) != 0) continue;
            BlockPos q = pos.offset(o[0], 0, o[1]);
            if (q.getX() < minX || q.getX() > minX + 15 || q.getZ() < minZ || q.getZ() > minZ + 15) continue;
            if (!level.getBlockState(q).isAir()) continue;
            BlockState under = level.getBlockState(q.below());
            if (!soil(under)) continue;
            level.setBlock(q, l, 2);
            if (o[0] == 0 && o[1] == 0 && rand.nextInt(2) == 0 && level.getBlockState(q.above()).isAir()) level.setBlock(q.above(), l, 2);
        }
    }

    private static void fallenLog(WorldGenLevel level, NoiseGenerator noise, int x, int z, int groundY, RandomSource rand,
            BlockPos.MutableBlockPos p, int minX, int minZ, float temp, String path) {
        Block log = has(path, "birch") ? Blocks.BIRCH_LOG : temp < 0.25f ? Blocks.SPRUCE_LOG : (temp > 0.8f ? Blocks.JUNGLE_LOG : Blocks.OAK_LOG);
        boolean alongX = rand.nextBoolean();
        int len = 3 + rand.nextInt(2);
        for (int k = 0; k < len; k++) {
            int lx = x + (alongX ? k : 0);
            int lz = z + (alongX ? 0 : k);
            if (lx > minX + 15 || lz > minZ + 15) return;
            p.set(lx, groundY + 1, lz);
            if (!level.getBlockState(p).isAir() || !soil(level.getBlockState(p.below()))) return;
        }
        BlockState state = log.defaultBlockState().setValue(RotatedPillarBlock.AXIS, alongX ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
        for (int k = 0; k < len; k++) {
            int lx = x + (alongX ? k : 0);
            int lz = z + (alongX ? 0 : k);
            p.set(lx, groundY + 1, lz);
            level.setBlock(p, state, 2);
            if (rand.nextInt(2) == 0 && level.getBlockState(p.above()).isAir()) level.setBlock(p.above(), Blocks.MOSS_CARPET.defaultBlockState(), 2);
        }
    }
}
