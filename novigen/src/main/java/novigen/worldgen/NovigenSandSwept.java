package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import novigen.NovigenRocks;
import novigen.util.NoiseGenerator;

/**
 * Sand Swept Savanna: the dry, balanced-warm country between the desert and the savanna (after a Hytale-style dry savanna): pale sand ground in
 * long smooth drifts, pockets of dry soil (grass, coarse dirt) where wide, flat-topped acacias and shrubs stand, banded sandstone and TFC claystone
 * strata laid bare on every slope, and landmarks that rise out of the sand: stepped flat-topped buttes and clusters of slender rock pillars.
 *
 * <ul>
 * <li>{@link #paint} runs inside {@link NovigenColumns#paintSurface}, so the real chunks and Noviux SeedGen paint the same ground.</li>
 * <li>{@link #populateLandmarks} builds the buttes and pillars as a pure function of the world seed and the position (a coarse cell grid of
 * landmarks, each column asks the landmarks around it for a height), so it is the same whichever chunk is generated first and writes only inside
 * its own chunk. It runs in {@code applyBiomeDecoration}, which SeedGen runs too.</li>
 * <li>{@link #populateLife} adds the dry plants: dead bushes, cacti, Dynamic Trees acacia undergrowth, grass tufts and scattered rock.</li>
 * </ul>
 * Written for Novigen; no code or data of other mods (the TFC rocks are Novigen's own copies under the EUPL, see {@link NovigenRocks}).
 */
public final class NovigenSandSwept {

    private NovigenSandSwept() {}

    public static final String ID = "novigen:sand_swept_savanna";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(NovigenColumns.biomeId(biome));
    }

    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState RED_SAND = Blocks.RED_SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();

    /** The strata, bottom to top as the noise walks them: vanilla sandstone and terracottas plus Novigen's TFC claystone, limestone and conglomerate. */
    private static volatile BlockState[] strata;

    private static BlockState[] strata() {
        BlockState[] s = strata;
        if (s == null) {
            BlockState terracotta = Blocks.TERRACOTTA.defaultBlockState();
            s = new BlockState[] {
                    SANDSTONE,
                    orElse(NovigenRocks.raw("claystone"), Blocks.BROWN_TERRACOTTA.defaultBlockState()),
                    terracotta,
                    SANDSTONE,
                    orElse(NovigenRocks.raw("limestone"), Blocks.SMOOTH_SANDSTONE.defaultBlockState()),
                    orElse(NovigenRocks.raw("claystone"), terracotta),
                    orElse(NovigenRocks.raw("conglomerate"), terracotta),
                    Blocks.BROWN_TERRACOTTA.defaultBlockState(),
                    SANDSTONE,
                    terracotta,
                    Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
                    orElse(NovigenRocks.raw("claystone"), Blocks.BROWN_TERRACOTTA.defaultBlockState()),
            };
            strata = s;
        }
        return s;
    }

    private static BlockState orElse(BlockState state, BlockState fallback) {
        return state != null ? state : fallback;
    }

    /** The rock of a column at height y: tilted, warped bands 1-3 blocks thick, never straight stripes. */
    static BlockState stratum(NoiseGenerator noise, int wx, int y, int wz) {
        float warp = noise.noise2(wx / 52.0f + 31.0f, wz / 52.0f - 17.0f) * 3.4f + noise.noise2(wx / 17.0f - 5.0f, wz / 17.0f + 9.0f) * 0.9f;
        float tilt = wx * 0.021f - wz * 0.034f; // the beds lean a little
        int band = (int) Math.floor((y + warp + tilt) * 0.43f);
        BlockState[] s = strata();
        // a hash of the band number picks the rock, so neighbouring bands differ and the same band has one colour everywhere
        int h = band * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        return s[Math.floorMod(h, s.length)];
    }

    // ------------------------------------------------------------------------------------------------------------ ground

    private static float soilField(NoiseGenerator noise, int wx, int wz) {
        return noise.noise2(wx / 44.0f + 101.0f, wz / 44.0f - 57.0f) * 0.65f + noise.noise2(wx / 12.0f + 3.0f, wz / 12.0f - 9.0f) * 0.35f;
    }

    /** True where the ground is a pocket of dry soil (the acacias and shrubs stand there) instead of sand. */
    static boolean soilPocket(NoiseGenerator noise, int wx, int wz) {
        return soilField(noise, wx, wz) > 0.34f;
    }

    static void paint(NovigenColumns.Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, int minY) {
        int above = topY - seaLevel;
        int step = NovigenRockyRidges.localStep(biomes, wx, wz, seaLevel);
        BlockState top;
        BlockState under;
        int depth = 4;
        boolean strataFace = false;
        float soil = soilField(noise, wx, wz);
        if (step >= 2 && above >= 2) {
            // every slope shows its beds
            strataFace = true;
            top = null;
            under = null;
            depth = 12;
        } else if (above <= 1) {
            top = SAND;
            under = SANDSTONE;
        } else if (soil > 0.34f && step <= 1) {
            top = soil < 0.44f ? COARSE : GRASS; // a rim of coarse dirt round every pocket of grass
            under = DIRT;
        } else {
            float redPatch = noise.noise2(wx / 61.0f - 83.0f, wz / 61.0f + 47.0f) * 0.7f + noise.noise2(wx / 9.0f + 7.0f, wz / 9.0f - 2.0f) * 0.3f;
            top = redPatch > 0.58f ? RED_SAND : SAND;
            under = SANDSTONE;
        }
        int n = 0;
        for (int y = topY; y >= Math.max(minY + 1, topY - depth); y--) {
            BlockState cur = col.get(y);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            if (strataFace) {
                col.set(y, stratum(noise, wx, y, wz));
            } else {
                col.set(y, n == 0 ? top : under);
            }
            n++;
        }
        if (!strataFace && n > 0 && above > 0 && (top == SAND || top == RED_SAND)) {
            NovigenColumns.smoothSand(col, biomes, noise, wx, wz, topY, seaLevel, top == RED_SAND);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ landmarks

    private static final int CELL = 80;
    private static final int REACH = 40; // no tower reaches farther than this from its centre (radius 17 + the satellites 24)

    enum Kind { BUTTE, SPIRE, KNOLL }

    /** One rock tower: a butte, a pillar or a low knoll. {@code ground} is the raw ground height at its centre. */
    record Tower(Kind kind, int x, int z, int r, int h, int ground) {}

    /** The towers of one grid cell: none in about 40% of the cells, else a butte with satellites, a cluster of pillars or a rocky knoll. */
    static List<Tower> towersOfCell(NovigenBiomeSource biomes, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + cx * 341873128712L + cz * 132897987541L + 0x5A17L);
        List<Tower> out = new ArrayList<>(4);
        if (r.nextDouble() > 0.62) return out;
        int x = cx * CELL + 14 + r.nextInt(CELL - 28);
        int z = cz * CELL + 14 + r.nextInt(CELL - 28);
        if (!is(biomes.getBiomeAtBlock(x, z))) return out;
        int ground = NovigenColumns.rawHeight(biomes, x, z, seaLevel);
        if (ground < seaLevel + 3) return out;
        double pick = r.nextDouble();
        if (pick < 0.34) {
            out.add(new Tower(Kind.BUTTE, x, z, 9 + r.nextInt(9), 9 + r.nextInt(13), ground));
            int sats = r.nextInt(3);
            for (int i = 0; i < sats; i++) {
                double a = r.nextDouble() * Math.PI * 2.0;
                double d = 17 + r.nextInt(8);
                int sx = x + (int) Math.round(Math.cos(a) * d);
                int sz = z + (int) Math.round(Math.sin(a) * d);
                out.add(new Tower(Kind.SPIRE, sx, sz, 2 + r.nextInt(2), 8 + r.nextInt(10), Math.max(seaLevel, NovigenColumns.rawHeight(biomes, sx, sz, seaLevel))));
            }
        } else if (pick < 0.78) {
            int count = 2 + r.nextInt(3);
            for (int i = 0; i < count; i++) {
                int sx = x + r.nextInt(15) - 7;
                int sz = z + r.nextInt(15) - 7;
                out.add(new Tower(Kind.SPIRE, sx, sz, 2 + r.nextInt(3), 14 + r.nextInt(23), Math.max(seaLevel, NovigenColumns.rawHeight(biomes, sx, sz, seaLevel))));
            }
        } else {
            out.add(new Tower(Kind.KNOLL, x, z, 5 + r.nextInt(4), 4 + r.nextInt(6), ground));
        }
        return out;
    }

    /** How many blocks above the tower's ground its rock stands at one column (0 outside it): flat tops with stepped ledges, slender pillars, low knolls. */
    static int profile(NoiseGenerator noise, Tower t, int wx, int wz) {
        int dx = wx - t.x();
        int dz = wz - t.z();
        float d = (float) Math.sqrt((double) dx * dx + (double) dz * dz);
        float edge = 1.0f + 0.24f * noise.noise2(wx / 6.0f + t.x() * 0.13f, wz / 6.0f + t.z() * 0.17f);
        float dn = d / (t.r() * edge);
        if (dn >= 1.0f) return 0;
        return switch (t.kind()) {
            case BUTTE -> {
                if (dn < 0.58f) {
                    yield t.h() + Math.round(noise.noise2(wx / 5.0f + 9.0f, wz / 5.0f - 4.0f)); // the top is level, give or take a block
                }
                float raw = t.h() * (1.0f - (dn - 0.58f) / 0.42f);
                int ledge = t.h() > 14 ? 4 : 3; // the sides come down in ledges
                yield Math.max(2, Math.min(t.h(), (int) Math.ceil(raw / ledge) * ledge));
            }
            case SPIRE -> Math.max(1, t.h() - (int) (dn * dn * dn * 5.0f));
            case KNOLL -> Math.max(1, (int) Math.ceil(t.h() * (1.0f - dn * dn)));
        };
    }

    /** The height of the rock of all towers around a column (the highest), as an absolute y, or {@code Integer.MIN_VALUE} when there is none. */
    static int towerTop(NoiseGenerator noise, List<Tower> near, int wx, int wz) {
        int best = Integer.MIN_VALUE;
        for (Tower t : near) {
            int p = profile(noise, t, wx, wz);
            if (p > 0) best = Math.max(best, t.ground() + p);
        }
        return best;
    }

    /** The towers whose reach touches the chunk. */
    static List<Tower> towersNear(NovigenBiomeSource biomes, long seed, ChunkPos chunkPos, int seaLevel) {
        int minX = chunkPos.getMinBlockX() - REACH;
        int maxX = chunkPos.getMaxBlockX() + REACH;
        int minZ = chunkPos.getMinBlockZ() - REACH;
        int maxZ = chunkPos.getMaxBlockZ() + REACH;
        List<Tower> out = new ArrayList<>();
        for (int cx = Math.floorDiv(minX, CELL); cx <= Math.floorDiv(maxX, CELL); cx++) {
            for (int cz = Math.floorDiv(minZ, CELL); cz <= Math.floorDiv(maxZ, CELL); cz++) {
                for (Tower t : towersOfCell(biomes, seed, cx, cz, seaLevel)) {
                    if (t.x() + t.r() * 2 >= minX && t.x() - t.r() * 2 <= maxX && t.z() + t.r() * 2 >= minZ && t.z() - t.r() * 2 <= maxZ) out.add(t);
                }
            }
        }
        return out;
    }

    /** The top block of a butte: dry grass and coarse dirt in pockets (acacias stand up there), else sand. */
    private static BlockState cap(NoiseGenerator noise, int wx, int wz, boolean flatTop) {
        if (!flatTop) return null;
        float s = soilField(noise, wx + 400, wz - 250);
        if (s > 0.12f) return s < 0.28f ? COARSE : GRASS;
        return noise.noise2(wx / 9.0f, wz / 9.0f) > 0.35f ? RED_SAND : SAND;
    }

    public static void populateLandmarks(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel) {
        long seed = level.getSeed();
        List<Tower> near = towersNear(biomes, seed, chunkPos, seaLevel);
        if (near.isEmpty()) return;
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minBuild = level.getMinBuildHeight();
        int maxBuild = level.getMaxBuildHeight() - 2;
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                int top = towerTop(noise, near, x, z);
                if (top == Integer.MIN_VALUE) continue;
                top = Math.min(top, maxBuild);
                int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z); // first free y
                // a sand layer or plant on the ground is part of the ground, not under the rock
                int y0 = surface;
                p.set(x, surface - 1, z);
                BlockState below = level.getBlockState(p);
                if (!below.getFluidState().isEmpty()) continue; // never into water
                if (!below.isCollisionShapeFullBlock(level, p)) y0 = surface - 1;
                if (y0 <= seaLevel || y0 > top) continue;
                boolean flatTop = false;
                for (Tower t : near) {
                    if (t.kind() == Kind.BUTTE && profile(noise, t, x, z) > 0 && t.ground() + profile(noise, t, x, z) == top
                            && Math.hypot(x - t.x(), z - t.z()) < t.r() * 0.58) {
                        flatTop = true;
                        break;
                    }
                }
                BlockState topCap = cap(noise, x, z, flatTop);
                for (int y = y0; y <= top && y < maxBuild && y >= minBuild; y++) {
                    p.set(x, y, z);
                    BlockState put;
                    if (y == top && topCap != null) put = topCap;
                    else if (topCap != null && topCap != SAND && topCap != RED_SAND && y >= top - 1 && y < top) put = DIRT;
                    else put = stratum(noise, x, y, z);
                    level.setBlock(p, put, 2);
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ life

    public static void populateLife(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (!is(biomes.getBiomeAtBlock(chunkPos.getMinBlockX() + 8, chunkPos.getMinBlockZ() + 8))
                && !is(biomes.getBiomeAtBlock(chunkPos.getMinBlockX() + 2, chunkPos.getMinBlockZ() + 2))
                && !is(biomes.getBiomeAtBlock(chunkPos.getMinBlockX() + 13, chunkPos.getMinBlockZ() + 13))) {
            return;
        }
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean dt = NovigenDynamicTrees.isAvailable();
        BlockState scatterRock = orElse(NovigenRocks.raw("claystone"), Blocks.TERRACOTTA.defaultBlockState());
        BlockState scatterRock2 = orElse(NovigenRocks.raw("conglomerate"), Blocks.BROWN_TERRACOTTA.defaultBlockState());
        for (int i = 0; i < 90; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            if (!is(biome)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel + 1) continue;
            p.set(x, y - 1, z);
            BlockState ground = level.getBlockState(p);
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;
            // drifting thickets with open sand between them
            float patch = noise.noise2(x / 23.0f + 311.0f, z / 23.0f - 129.0f) * 0.7f + noise.noise2(x / 7.0f - 41.0f, z / 7.0f + 13.0f) * 0.3f;
            if (rand.nextFloat() > 0.45f + patch * 0.5f) continue;
            double[] climate = biomes.climateAt(x, z);
            float roll = rand.nextFloat();
            boolean soil = ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.DIRT);
            boolean sand = ground.is(Blocks.SAND) || ground.is(Blocks.RED_SAND);
            if (soil) {
                if (roll < 0.40f && dt) {
                    NovigenDynamicTrees.tryPlaceBush(level, chunkPos, biome, x, y, z, ground, (float) climate[0], (float) climate[1], rand);
                } else if (roll < 0.70f) {
                    BlockState tall = Blocks.TALL_GRASS.defaultBlockState();
                    if (ground.is(Blocks.GRASS_BLOCK) && roll < 0.50f && level.getBlockState(p.above()).isAir()) {
                        level.setBlock(p, tall, 2);
                        level.setBlock(p.above(), tall.setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
                    } else if (ground.is(Blocks.GRASS_BLOCK)) {
                        level.setBlock(p, Blocks.GRASS.defaultBlockState(), 2);
                    } else {
                        level.setBlock(p, Blocks.DEAD_BUSH.defaultBlockState(), 2);
                    }
                } else if (roll < 0.85f) {
                    level.setBlock(p, Blocks.DEAD_BUSH.defaultBlockState(), 2);
                }
            } else if (sand) {
                if (roll < 0.10f) {
                    // a cactus, one to three high (never beside a solid block: it must survive)
                    int h = 1 + rand.nextInt(3);
                    BlockState cactus = Blocks.CACTUS.defaultBlockState();
                    for (int k = 0; k < h; k++) {
                        p.set(x, y + k, z);
                        if (!cactus.canSurvive(level, p)) break;
                        level.setBlock(p, cactus, 2);
                    }
                } else if (roll < 0.40f) {
                    level.setBlock(p, Blocks.DEAD_BUSH.defaultBlockState(), 2);
                } else if (roll < 0.47f) {
                    // a scatter of fallen rock: one or two blocks of the beds the buttes are made of
                    level.setBlock(p, rand.nextBoolean() ? scatterRock : scatterRock2, 2);
                    if (rand.nextFloat() < 0.4f) {
                        p.set(x + (rand.nextBoolean() ? 1 : -1), y, z);
                        if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).is(Blocks.SAND)) level.setBlock(p, scatterRock, 2);
                    }
                }
            }
        }
    }
}
