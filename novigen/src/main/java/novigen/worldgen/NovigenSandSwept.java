package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.registries.RegistryObject;

import novigen.NovigenRedRocks;
import novigen.NovigenRocks;
import novigen.util.NoiseGenerator;

/**
 * Sand Swept Savanna: the dry, balanced-warm country between the desert and the savanna (after a Hytale-style dry savanna): pale sand ground in
 * long smooth drifts, pockets of dry soil (grass, coarse dirt) where wide, flat-topped acacias and shrubs stand, red beds laid bare on every slope, and the
 * red mesas, arches, spires and desert rocks of {@link NovigenSandSweptRocks} that rise out of the sand.
 *
 * <ul>
 * <li>{@link #paint} runs inside {@link NovigenColumns#paintSurface}, so the real chunks and Noviux SeedGen paint the same ground.</li>
 * <li>{@link #populateLandmarks} builds the rocks as a pure function of the world seed and the position (prefabs on coarse cell grids, each column asks the
 * rocks around it what they put there), so it is the same whichever chunk is generated first and writes only inside its own chunk. It runs in {@code applyBiomeDecoration}, which SeedGen runs too.</li>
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

    /** The beds: mostly the red rock of the mesas ({@link NovigenSandSweptRocks#red}, null here), with sandstone and Novigen's TFC claystone and conglomerate between. */
    private static volatile BlockState[] strata;

    private static BlockState[] strata() {
        BlockState[] s = strata;
        if (s == null) {
            BlockState claystone = orElse(NovigenRocks.raw("claystone"), Blocks.PACKED_MUD.defaultBlockState());
            // null: the red rock of the mesas, which most beds are made of
            s = new BlockState[] { null, SANDSTONE, null, null, claystone, null, Blocks.SMOOTH_SANDSTONE.defaultBlockState(), null, null,
                    orElse(NovigenRocks.raw("conglomerate"), claystone), null };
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
        BlockState bed = s[Math.floorMod(h, s.length)];
        return bed != null ? bed : NovigenSandSweptRocks.red(noise, wx, y, wz);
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
            top = redPatch > 0.80f ? RED_SAND : SAND;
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

    /** The boxes of the structure parts around a chunk that stand on or over the ground: no rock is built into them. */
    private static List<BoundingBox> builtBoxes(StructureManager structures, ChunkPos chunkPos, int seaLevel) {
        List<BoundingBox> out = new ArrayList<>();
        if (structures == null) return out;
        for (StructureStart start : structures.startsForStructure(chunkPos, s -> true)) {
            for (StructurePiece piece : start.getPieces()) {
                BoundingBox box = piece.getBoundingBox();
                if (box.maxY() >= seaLevel && box.intersects(chunkPos.getMinBlockX() - 2, chunkPos.getMinBlockZ() - 2, chunkPos.getMaxBlockX() + 2, chunkPos.getMaxBlockZ() + 2)) out.add(box);
            }
        }
        return out;
    }

    private static boolean built(List<BoundingBox> boxes, int x, int z, int ground) {
        for (BoundingBox b : boxes) {
            if (b.maxY() >= ground - 1 && x >= b.minX() - 2 && x <= b.maxX() + 2 && z >= b.minZ() - 2 && z <= b.maxZ() + 2) return true;
        }
        return false;
    }

    /** Builds the mesas, arches, spires and desert rocks ({@link NovigenSandSweptRocks}) of one chunk, inside the chunk only. */
    public static void populateLandmarks(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, StructureManager structures, int seaLevel) {
        ServerLevel server = level.getLevel();
        NovigenSandSweptRocks.Built places = server == null ? NovigenSandSweptRocks.Built.NONE
                : (x, z, radius) -> NovigenSandSweptRocks.builtPlaces(server.getChunkSource().getGeneratorState(), NovigenSandSwept::is).near(x, z, radius);
        List<NovigenSandSweptRocks.Rock> near = NovigenSandSweptRocks.near(biomes, places, level.getSeed(), chunkPos, seaLevel);
        NovigenSandSweptRocks.Built desert = server == null ? NovigenSandSweptRocks.Built.NONE
                : (x, z, radius) -> NovigenSandSweptRocks.builtPlaces(server.getChunkSource().getGeneratorState(), NovigenSandSweptRocks::dunes).near(x, z, radius);
        NovigenSandSweptRocks.nearOnIslands(near, biomes, desert, level.getSeed(), chunkPos, seaLevel);
        build(level, chunkPos, near, structures, seaLevel);
    }

    /** Sets the part of the rocks that lies in this chunk and returns the top of every column of rock. */
    static List<NovigenSnowCleanup.RockTop> build(WorldGenLevel level, ChunkPos chunkPos, List<NovigenSandSweptRocks.Rock> near, StructureManager structures, int seaLevel) {
        if (near.isEmpty()) return List.of();
        List<NovigenSnowCleanup.RockTop> tops = new ArrayList<>();
        List<BoundingBox> boxes = builtBoxes(structures, chunkPos, seaLevel);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minBuild = level.getMinBuildHeight();
        int maxBuild = level.getMaxBuildHeight() - 2;
        BlockState[] blocks = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT];
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                // down to the ground itself: past plants, sand layers and trees that lie or stand on it
                BlockState ground = level.getBlockState(p.set(x, y, z));
                while (y > minBuild && ground.getFluidState().isEmpty()
                        && (ground.isAir() || ground.is(BlockTags.LEAVES) || ground.is(BlockTags.LOGS) || !ground.isCollisionShapeFullBlock(level, p))) {
                    ground = level.getBlockState(p.set(x, --y, z));
                }
                if (y <= minBuild || y < seaLevel || !ground.getFluidState().isEmpty() || built(boxes, x, z, y)) continue; // never into water or a building
                int top = NovigenSandSweptRocks.column(near, x, z, y, blocks);
                for (int i = 0; i <= top && y + i < maxBuild; i++) {
                    if (blocks[i] != null) {
                        level.setBlock(p.set(x, y + i, z), blocks[i], 2);
                    } else if (i == 1 && blocks[0] != null) {
                        clearPlant(level, p.set(x, y + 1, z)); // the grass or sand layer that lay on the old ground block
                    }
                }
                if (top == 0) clearPlant(level, p.set(x, y + 1, z));
                if (top > 0 && y + top < maxBuild) tops.add(new NovigenSnowCleanup.RockTop(x, y + top, z, blocks[top]));
            }
        }
        return tops;
    }

    private static void clearPlant(WorldGenLevel level, BlockPos.MutableBlockPos p) {
        BlockState state = level.getBlockState(p);
        if (state.isAir() || !state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.isCollisionShapeFullBlock(level, p)) return;
        if (state.getBlock() instanceof novigen.block.SandLayerBlock || state.is(Blocks.SNOW)) return; // sand on sand, snow on snow
        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        p.move(0, 1, 0);
        if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
    }

    // ------------------------------------------------------------------------------------------------------------ life

    /** Makes whole sand of the sand layer at {@code p} (a thin one goes, a thick one is filled up) and returns the y above it, or {@code MIN_VALUE} if it lies on something else. */
    private static int plantBed(WorldGenLevel level, BlockPos.MutableBlockPos p, BlockState layer) {
        int y = p.getY();
        BlockState under = level.getBlockState(p.move(0, -1, 0));
        p.move(0, 1, 0);
        if (!under.is(Blocks.SAND) && !under.is(Blocks.RED_SAND)) return Integer.MIN_VALUE;
        boolean thin = layer.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) <= 4;
        level.setBlock(p, thin ? Blocks.AIR.defaultBlockState() : under, 2);
        return thin ? y : y + 1;
    }

    /** The bare stones of the desert rocks and mesas, on which dead coral stands like small grey thornbushes. */
    private static boolean rock(BlockState s) {
        return s.is(Blocks.GRANITE) || s.is(Blocks.ANDESITE) || is(s, NovigenRedRocks.RED) || is(s, NovigenRedRocks.SPECKLED) || is(s, NovigenRedRocks.DUSKY) || is(s, NovigenRedRocks.LAYERED);
    }

    private static boolean is(BlockState s, RegistryObject<Block> block) {
        return block.isPresent() && s.is(block.get());
    }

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
        BlockState scatterRock = NovigenRedRocks.or(NovigenRedRocks.RED, Blocks.TERRACOTTA.defaultBlockState());
        BlockState scatterRock2 = NovigenRedRocks.or(NovigenRedRocks.SPECKLED, Blocks.GRANITE.defaultBlockState());
        BlockState tuft = NovigenRedRocks.or(NovigenRedRocks.DRY_TUFT, Blocks.DEAD_BUSH.defaultBlockState());
        for (int i = 0; i < 90; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            if (!is(biome)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            // the first height map does not know the rocks built since: on them it is the top of the column
            if (!level.getBlockState(p.set(x, y, z)).isAir()) y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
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
            if (roll < 0.28f && ground.getBlock() instanceof novigen.block.SandLayerBlock && ground.getFluidState().isEmpty()) {
                // plants stand on whole sand, and nearly all of this ground carries a sand layer: dig a thin one away, fill a thick one up
                y = plantBed(level, p.set(x, y - 1, z), ground);
                if (y == Integer.MIN_VALUE) continue;
                p.set(x, y, z);
                sand = true;
            }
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
            } else if (rock(ground)) {
                // seldom on the great walls' own ledges
                if (roll < 0.16f && level.getFluidState(p).isEmpty()) {
                    BlockState thorn = (roll < 0.06f ? Blocks.DEAD_FIRE_CORAL : (roll < 0.11f ? Blocks.DEAD_HORN_CORAL : Blocks.DEAD_BUBBLE_CORAL)).defaultBlockState()
                            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, false);
                    if (thorn.canSurvive(level, p)) level.setBlock(p, thorn, 2);
                }
            } else if (sand) {
                if (roll < 0.022f) {
                    // a cactus, one to three high (never beside a solid block: it must survive)
                    int h = 1 + rand.nextInt(3);
                    BlockState cactus = Blocks.CACTUS.defaultBlockState();
                    for (int k = 0; k < h; k++) {
                        p.set(x, y + k, z);
                        if (!cactus.canSurvive(level, p)) break;
                        level.setBlock(p, cactus, 2);
                    }
                } else if (roll < 0.25f) {
                    level.setBlock(p, roll < 0.19f ? tuft : Blocks.DEAD_BUSH.defaultBlockState(), 2);
                } else if (roll < 0.28f) {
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
