package rwg2.worldgen;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import rwg2.config.Rwg2Config;
import rwg2.util.ContinentalNoise;
import rwg2.util.NoiseGenerator;

/**
 * 1.20.1 ChunkGenerator implementing RWG2's realistic continental, island,
 * mountain, river, and volcano terrain heightfield and surface generation.
 */
public class RwgChunkGenerator extends ChunkGenerator {

    public static final Codec<RwgChunkGenerator> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            RwgBiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.rwgBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.settings)
    ).apply(instance, RwgChunkGenerator::new));

    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState RED_SAND = Blocks.RED_SAND.defaultBlockState();
    private static final BlockState TERRACOTTA = Blocks.TERRACOTTA.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState BASALT = Blocks.BASALT.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();

    private final RwgBiomeSource rwgBiomeSource;
    private final Holder<NoiseGeneratorSettings> settings;
    private final NoiseBasedChunkGenerator vanillaDelegate;

    public RwgChunkGenerator(RwgBiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings) {
        super(biomeSource);
        this.rwgBiomeSource = biomeSource;
        this.settings = settings;
        this.vanillaDelegate = new NoiseBasedChunkGenerator(biomeSource, settings);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public RwgBiomeSource getRwgBiomeSource() {
        return rwgBiomeSource;
    }

    @Override
    public void applyCarvers(
            WorldGenRegion level,
            long seed,
            RandomState randomState,
            BiomeManager biomeManager,
            StructureManager structureManager,
            ChunkAccess chunk,
            GenerationStep.Carving carving) {
        rwgBiomeSource.initForSeed(seed);
        if (carving == GenerationStep.Carving.AIR) {
            carveUndergroundRivers(chunk);
            carveRiverMouths(chunk, seed);
        }
        if (Rwg2Config.generateCaves) {
            vanillaDelegate.applyCarvers(level, seed, randomState, biomeManager, structureManager, chunk, carving);

            // Prevent vanilla carvers from punching air holes through ocean water or the ocean floor
            ChunkPos chunkPos = chunk.getPos();
            int minX = chunkPos.getMinBlockX();
            int minZ = chunkPos.getMinBlockZ();
            int seaLevel = getSeaLevel();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int surfaceY = computeHeight(minX + lx, minZ + lz, seaLevel);
                    if (surfaceY < seaLevel) {
                        for (int y = surfaceY + 1; y <= seaLevel; y++) {
                            pos.set(lx, y, lz);
                            if (chunk.getBlockState(pos).isAir()) {
                                chunk.setBlockState(pos, WATER, false);
                            }
                        }
                        for (int y = Math.max(getMinY() + 5, surfaceY - 1); y <= surfaceY; y++) {
                            pos.set(lx, y, lz);
                            if (chunk.getBlockState(pos).isAir()) {
                                chunk.setBlockState(pos, y < 0 ? DEEPSLATE : STONE, false);
                            }
                        }
                    }
                }
            }
        }
    }

    private static final int MOUTH_CELL = 112;
    private static final int MOUTH_MAX_RADIUS = 8;

    /** Hash for deterministic per-cell randomness (shared by every chunk touching the cell). */
    private static long mix(long a, long b, long seed) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ seed;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return h;
    }

    /**
     * Cave mouths: now and then a funnel-shaped sinkhole opens from a hillside down onto an underground river, so
     * the river can be seen and entered from the surface. Cells are world-aligned and decided by hash, so chunks
     * agree with each other and there are no seams.
     */
    private void carveRiverMouths(ChunkAccess chunk, long seed) {
        NoiseGenerator noise = rwgBiomeSource.getTerrainNoise();
        ChunkPos cp = chunk.getPos();
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int cellX0 = Math.floorDiv(minX - MOUTH_MAX_RADIUS, MOUTH_CELL);
        int cellX1 = Math.floorDiv(minX + 15 + MOUTH_MAX_RADIUS, MOUTH_CELL);
        int cellZ0 = Math.floorDiv(minZ - MOUTH_MAX_RADIUS, MOUTH_CELL);
        int cellZ1 = Math.floorDiv(minZ + 15 + MOUTH_MAX_RADIUS, MOUTH_CELL);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int cx = cellX0; cx <= cellX1; cx++) {
            for (int cz = cellZ0; cz <= cellZ1; cz++) {
                long h = mix(cx, cz, seed);
                if ((h & 3) != 0) continue; // roughly one cell in four tries
                // First hashed candidate lying on an underground river and on dry high ground
                int mx = 0, mz = 0, surf = 0, floorY = 0;
                boolean found = false;
                for (int i = 0; i < 10 && !found; i++) {
                    long hh = mix(cx * 31L + i, cz * 17L - i, seed ^ 0x5DEECE66DL);
                    int px = cx * MOUTH_CELL + (int) ((hh >>> 8) & 0x7F) % MOUTH_CELL;
                    int pz = cz * MOUTH_CELL + (int) ((hh >>> 24) & 0x7F) % MOUTH_CELL;
                    if (RwgTerrain.undergroundRiverDistance(noise, px, pz) > 0.35f) continue;
                    int sy = computeHeight(px, pz, seaLevel);
                    int fy = RwgTerrain.undergroundRiverFloor(noise, px, pz);
                    if (sy < seaLevel + 4 || sy - fy > 90 || sy - fy < 14) continue;
                    mx = px; mz = pz; surf = sy; floorY = fy; found = true;
                }
                if (!found) continue;
                int bottom = floorY + 2;
                int height = surf - bottom;
                for (int dx = -MOUTH_MAX_RADIUS; dx <= MOUTH_MAX_RADIUS; dx++) {
                    for (int dz = -MOUTH_MAX_RADIUS; dz <= MOUTH_MAX_RADIUS; dz++) {
                        int wx = mx + dx;
                        int wz = mz + dz;
                        if (wx < minX || wx > minX + 15 || wz < minZ || wz > minZ + 15) continue;
                        double dist = Math.sqrt(dx * dx + dz * dz);
                        int colSurf = computeHeight(wx, wz, seaLevel);
                        for (int y = bottom; y <= Math.min(colSurf, surf + 3); y++) {
                            double t = (y - bottom) / (double) Math.max(1, height);
                            double radius = 3.0 + 5.0 * t * t + 0.9 * Math.sin(y * 0.7 + mx * 0.3);
                            if (dist > radius) continue;
                            pos.set(wx - minX, y, wz - minZ);
                            BlockState cur = chunk.getBlockState(pos);
                            if (cur.is(Blocks.BEDROCK) || cur.getFluidState().isSource()) continue;
                            chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
                        }
                    }
                }
            }
        }
    }

    /** Carves Tectonic-style underground rivers: water-filled channels with an air gap, well below the surface. */
    private void carveUndergroundRivers(ChunkAccess chunk) {
        NoiseGenerator noise = rwgBiomeSource.getTerrainNoise();
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int minCarveY = getMinY() + 8;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                float d = RwgTerrain.undergroundRiverDistance(noise, wx, wz);
                if (d >= 1.0f) continue;
                int surfaceY = computeHeight(wx, wz, seaLevel);
                int floorY = RwgTerrain.undergroundRiverFloor(noise, wx, wz);
                float s = (float) Math.sqrt(1.0f - d * d);
                int bottom = floorY - Math.round(2.0f * s);
                int ceiling = floorY + 2 + Math.round(5.0f * s);
                // Stay well under the surface (and any ocean/river bed) and above the bedrock layer
                if (bottom < minCarveY || ceiling > surfaceY - 6) continue;
                int waterTop = floorY + 1;
                for (int y = bottom; y <= ceiling; y++) {
                    pos.set(lx, y, lz);
                    BlockState cur = chunk.getBlockState(pos);
                    if (cur.is(Blocks.BEDROCK)) continue;
                    chunk.setBlockState(pos, y <= waterTop ? WATER : Blocks.AIR.defaultBlockState(), false);
                }
            }
        }
    }

    @Override
    public void buildSurface(
            WorldGenRegion level,
            StructureManager structureManager,
            RandomState randomState,
            ChunkAccess chunk) {
        rwgBiomeSource.initForSeed(level.getSeed());
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        List<StructureTerrainBlender.FootprintRegion> structureRegions =
                StructureTerrainBlender.collectRegions(structureManager, chunkPos);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        NoiseGenerator noise = rwgBiomeSource.getTerrainNoise();

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int topY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz);
                if (topY <= minY) continue;

                Holder<Biome> biome = rwgBiomeSource.getBiomeAtBlock(wx, wz);
                String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("");

                int selfH = topY - 1;
                int hL = lx > 0 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx - 1, lz) - 1
                        : effectiveNeighborHeight(wx - 1, wz, minY, maxY, seaLevel, structureRegions);
                int hR = lx < 15 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx + 1, lz) - 1
                        : effectiveNeighborHeight(wx + 1, wz, minY, maxY, seaLevel, structureRegions);
                int hD = lz > 0 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz - 1) - 1
                        : effectiveNeighborHeight(wx, wz - 1, minY, maxY, seaLevel, structureRegions);
                int hU = lz < 15 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz + 1) - 1
                        : effectiveNeighborHeight(wx, wz + 1, minY, maxY, seaLevel, structureRegions);
                int maxDiff = Math.max(
                        Math.max(Math.abs(selfH - hL), Math.abs(selfH - hR)),
                        Math.max(Math.abs(selfH - hD), Math.abs(selfH - hU))
                );
                boolean inStructureBlend = !structureRegions.isEmpty()
                        && StructureTerrainBlender.blendColumn(
                                wx, wz, computeHeight(wx, wz, seaLevel), minY, maxY, structureRegions).blendWeight() > 0.15;
                int slopeDiff = (inStructureBlend && maxDiff <= 3) ? 1 : maxDiff;
                float detailNoise = noise.noise2(wx * 0.16f, wz * 0.16f);
                boolean isVolcano = isNearVolcano(wx, wz) || biomeId.equals("biomesoplenty:volcano");

                float canyonVal = RwgTerrain.canyonMask(noise, wx, wz);
                if (!isVolcano && topY >= seaLevel - 1
                        && ((canyonVal + detailNoise * 0.16f > 0.48f) || (isBadlandsBiome(biome) && canyonVal > 0.28f))) {
                    paintCanyon(chunk, noise, lx, lz, wx, wz, topY, maxDiff, seaLevel, minY, canyonVal);
                    continue;
                }

                BlockState topBlock = GRASS;
                BlockState fillerBlock = DIRT;

                if (isVolcano && topY > seaLevel + 18) {
                    topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                    fillerBlock = BASALT;
                } else if (biomeId.equals("biomesoplenty:volcanic_plains")) {
                    topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                    fillerBlock = BASALT;
                } else if (biomeId.startsWith("terralith:")) {
                    String p = biomeId.substring("terralith:".length());
                    if (p.equals("gravel_desert") || p.equals("gravel_beach")) {
                        topBlock = GRAVEL;
                        fillerBlock = GRAVEL;
                    } else if (p.contains("desert") || p.contains("sands") || p.contains("oasis")
                            || p.equals("sandstone_valley")) {
                        topBlock = SAND;
                        fillerBlock = SANDSTONE;
                    } else if (p.contains("mesa") || p.contains("bryce") || p.contains("badlands")) {
                        topBlock = p.startsWith("white") ? SAND : RED_SAND;
                        fillerBlock = TERRACOTTA;
                    } else if (p.equals("yellowstone") || p.contains("volcanic") || p.equals("basalt_cliffs")) {
                        topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                        fillerBlock = BASALT;
                    } else if (p.contains("glacial") || p.contains("frozen") || p.equals("snowy_shield")
                            || p.equals("ice_marsh")) {
                        topBlock = topY >= seaLevel ? SNOW_BLOCK : GRAVEL;
                        fillerBlock = DIRT;
                    } else if (p.contains("cliffs") || p.contains("spires") || p.contains("peaks")) {
                        topBlock = maxDiff >= 2 ? STONE : GRAVEL;
                        fillerBlock = STONE;
                    } else if (p.contains("ashen") || p.equals("fractured_savanna")) {
                        topBlock = Blocks.COARSE_DIRT.defaultBlockState();
                        fillerBlock = DIRT;
                    }
                } else if (biome.is(Biomes.DESERT) || biome.is(Biomes.BEACH)
                        || biomeId.equals("biomesoplenty:dune_beach")
                        || biomeId.equals("biomesoplenty:lush_desert")) {
                    topBlock = SAND;
                    fillerBlock = SANDSTONE;
                } else if (biome.is(Biomes.SNOWY_BEACH) || biomeId.equals("biomesoplenty:cold_desert")) {
                    topBlock = topY > seaLevel + 4 && maxDiff < 2 ? SNOW_BLOCK : SAND;
                    fillerBlock = SAND;
                } else if (biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS)) {
                    topBlock = RED_SAND;
                    fillerBlock = TERRACOTTA;
                } else if (biome.is(Biomes.STONY_SHORE) || biome.is(Biomes.STONY_PEAKS)
                        || biomeId.equals("biomesoplenty:gravel_beach")
                        || biomeId.equals("biomesoplenty:crag")) {
                    topBlock = maxDiff >= 2 || topY > seaLevel + 12 ? STONE : GRAVEL;
                    fillerBlock = STONE;
                } else if (biomeId.equals("biomesoplenty:wasteland") || biomeId.equals("biomesoplenty:wasteland_steppe")) {
                    topBlock = maxDiff >= 2 ? GRAVEL : Blocks.COARSE_DIRT.defaultBlockState();
                    fillerBlock = DIRT;
                } else if (biome.is(Biomes.JAGGED_PEAKS) || biome.is(Biomes.ICE_SPIKES)) {
                    float cirqueSnow = RwgMountains.cirqueOrGullyFactor(noise, wx, wz);
                    if ((topY > 125 + detailNoise * 8.0f && maxDiff <= 2) || (cirqueSnow > 0.45f && maxDiff <= 2 && topY > 88)) {
                        topBlock = SNOW_BLOCK;
                        fillerBlock = STONE;
                    } else {
                        topBlock = maxDiff >= 3 ? Blocks.DEEPSLATE.defaultBlockState()
                                : (detailNoise > 0.1f ? Blocks.ANDESITE.defaultBlockState() : STONE);
                        fillerBlock = STONE;
                    }
                } else if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.SNOWY_TAIGA)
                        || biome.is(Biomes.SNOWY_SLOPES) || biome.is(Biomes.GROVE) || biome.is(Biomes.FROZEN_PEAKS)
                        || biomeId.startsWith("biomesoplenty:snowy_")
                        || biomeId.equals("biomesoplenty:wintry_origin_valley")) {
                    if (slopeDiff >= 3 && !inStructureBlend) {
                        topBlock = STONE;
                        fillerBlock = STONE;
                    } else {
                        topBlock = topY >= seaLevel ? SNOW_BLOCK : GRAVEL;
                        fillerBlock = DIRT;
                    }
                } else if (topY < seaLevel - 1) {
                    topBlock = detailNoise > 0.15f ? GRAVEL : SAND;
                    fillerBlock = DIRT;
                } else if (topY > seaLevel + 85 + detailNoise * 10.0f && slopeDiff <= 2) {
                    topBlock = SNOW_BLOCK;
                    fillerBlock = STONE;
                } else if (slopeDiff >= 3 || (topY > 92 + detailNoise * 7.0f && slopeDiff >= 2) || (topY > 136 + detailNoise * 10.0f && !inStructureBlend)) {
                    // Exposed rocky mountain faces: varied strata (andesite, stone, cobble, tuff, gravel scree)
                    float strata = noise.noise2(wx * 0.055f, wz * 0.055f + topY * 0.14f);
                    if (maxDiff == 2 && topY < 130 && detailNoise < -0.15f) {
                        topBlock = GRAVEL;
                    } else if (strata > 0.30f) {
                        topBlock = Blocks.ANDESITE.defaultBlockState();
                    } else if (strata < -0.35f) {
                        topBlock = topY > 140 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.TUFF.defaultBlockState();
                    } else {
                        topBlock = STONE;
                    }
                    fillerBlock = STONE;
                } else if (!biomeId.startsWith("minecraft:") && !biomeId.startsWith("terralith:") && !biomeId.startsWith("biomesoplenty:")) {
                    String path = biomeId.contains(":") ? biomeId.substring(biomeId.indexOf(':') + 1) : biomeId;
                    float baseTemp = biome.value().getBaseTemperature();
                    if (biome.is(BiomeTags.IS_BADLANDS) || path.contains("badlands") || path.contains("mesa") || path.contains("canyon")) {
                        topBlock = RED_SAND;
                        fillerBlock = TERRACOTTA;
                    } else if (biome.is(BiomeTags.IS_BEACH) || path.contains("desert") || path.contains("dunes")
                            || path.contains("sands") || path.contains("oasis")
                            || (baseTemp >= 1.5f && !biome.is(BiomeTags.IS_SAVANNA) && !biome.is(BiomeTags.IS_JUNGLE))) {
                        topBlock = SAND;
                        fillerBlock = SANDSTONE;
                    } else if (path.contains("volcan") || path.contains("basalt") || path.contains("caldera")) {
                        topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                        fillerBlock = BASALT;
                    } else if (path.contains("ashen") || path.contains("wasteland")) {
                        topBlock = maxDiff >= 2 ? GRAVEL : Blocks.COARSE_DIRT.defaultBlockState();
                        fillerBlock = DIRT;
                    } else if (baseTemp < 0.15f || path.contains("snow") || path.contains("frozen") || path.contains("glacial")
                            || path.contains("ice") || path.contains("tundra") || path.contains("wintry")) {
                        topBlock = topY >= seaLevel ? SNOW_BLOCK : GRAVEL;
                        fillerBlock = DIRT;
                    } else if ((biome.is(BiomeTags.IS_MOUNTAIN) || path.contains("crag") || path.contains("cliffs")
                            || path.contains("peaks") || path.contains("spires")) && maxDiff >= 2) {
                        topBlock = STONE;
                        fillerBlock = STONE;
                    }
                }

                // Replace top 4 blocks with surface/filler
                int depth = 0;
                for (int y = topY; y >= Math.max(minY + 1, topY - 4); y--) {
                    pos.set(lx, y, lz);
                    BlockState cur = chunk.getBlockState(pos);
                    if (cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE)) {
                        chunk.setBlockState(pos, depth == 0 ? topBlock : fillerBlock, false);
                        depth++;
                    }
                }
            }
        }
    }

    private static final BlockState[] CANYON_BANDS = {
            Blocks.TERRACOTTA.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
            Blocks.RED_SANDSTONE.defaultBlockState(), Blocks.RED_TERRACOTTA.defaultBlockState(),
            Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.BROWN_TERRACOTTA.defaultBlockState()
    };

    private static boolean isBadlandsBiome(Holder<Biome> biome) {
        return biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.WOODED_BADLANDS);
    }

    /** Banded terracotta layer for a Y, after RWG2's CanyonColor. */
    private static BlockState canyonBand(NoiseGenerator noise, int y) {
        float n = 3.0f + noise.noise1(y / 5.0f) * 8.0f;
        n = n < 0.0f ? 0.0f : n > 5.9f ? 5.9f : n;
        return CANYON_BANDS[(int) n];
    }

    /**
     * RWG2 SurfaceCanyon: cliffs and deep layers are banded terracotta; flat mesa tops and gorge floors get grass
     * with the odd coarse-dirt patch. Edges fade depth so canyon walls never slice cleanly against stone hills.
     */
    private void paintCanyon(ChunkAccess chunk, NoiseGenerator noise, int lx, int lz, int wx, int wz, int topY,
            int maxDiff, int seaLevel, int minY, float canyonVal) {
        boolean cliff = maxDiff >= 2;
        boolean patch = ((wx * 73856093) ^ (wz * 19349663)) % 5 == 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int maxPaintDepth = canyonVal >= 0.65f ? 48 : 8 + Math.round(Math.max(0.0f, canyonVal - 0.30f) * 40.0f);
        int depth = 0;
        for (int y = topY; y >= Math.max(minY + 1, Math.max(seaLevel - 2, topY - maxPaintDepth)); y--) {
            pos.set(lx, y, lz);
            BlockState cur = chunk.getBlockState(pos);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            BlockState out;
            if (cliff || depth > 4) {
                out = canyonBand(noise, y);
            } else if (topY < seaLevel + 1) {
                out = depth == 0 ? SAND : DIRT;
            } else if (depth == 0) {
                out = patch ? Blocks.COARSE_DIRT.defaultBlockState() : GRASS;
            } else {
                out = DIRT;
            }
            chunk.setBlockState(pos, out, false);
            depth++;
        }
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        vanillaDelegate.spawnOriginalMobs(level);
    }

    @Override
    public int getGenDepth() {
        return settings.value().noiseSettings().height();
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(
            Executor executor,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            ChunkAccess chunk) {
        return CompletableFuture.supplyAsync(() -> {
            ChunkPos chunkPos = chunk.getPos();
            int minX = chunkPos.getMinBlockX();
            int minZ = chunkPos.getMinBlockZ();
            int minY = getMinY();
            int maxY = minY + getGenDepth() - 1;
            int seaLevel = getSeaLevel();

            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            List<StructureTerrainBlender.FootprintRegion> structureRegions =
                    StructureTerrainBlender.collectRegions(structureManager, chunkPos);

            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int wx = minX + lx;
                    int wz = minZ + lz;
                    int surfaceY = Math.max(minY + 5, Math.min(maxY - 4, computeHeight(wx, wz, seaLevel)));

                    // Smoothly blend structure foundations & hillside skirts without creating rectangular monoliths
                    if (!structureRegions.isEmpty()) {
                        surfaceY = StructureTerrainBlender.blendColumn(
                                wx, wz, surfaceY, minY, maxY, structureRegions).surfaceY();
                    }

                    // Bedrock floor
                    for (int y = minY; y < minY + 5; y++) {
                        boolean placeBedrock = y == minY || ((wx * 31 + wz * 17 + y * 13) & 3) == 0;
                        if (placeBedrock) {
                            pos.set(lx, y, lz);
                            chunk.setBlockState(pos, BEDROCK, false);
                        } else {
                            pos.set(lx, y, lz);
                            chunk.setBlockState(pos, DEEPSLATE, false);
                        }
                    }

                    // Solid terrain
                    for (int y = minY + 5; y <= surfaceY; y++) {
                        pos.set(lx, y, lz);
                        BlockState state = y < 0 ? DEEPSLATE : STONE;
                        chunk.setBlockState(pos, state, false);
                    }

                    // Water fill up to seaLevel
                    for (int y = surfaceY + 1; y <= seaLevel; y++) {
                        pos.set(lx, y, lz);
                        chunk.setBlockState(pos, WATER, false);
                    }

                    oceanFloor.update(lx, surfaceY, lz, STONE);
                    worldSurface.update(lx, Math.max(surfaceY, seaLevel), lz, surfaceY < seaLevel ? WATER : STONE);
                }
            }
            return chunk;
        }, executor);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        rwgBiomeSource.initForSeed(level.getSeed());
        try {
            super.applyBiomeDecoration(level, chunk, structureManager);
        } catch (RuntimeException e) {
            if (e.getMessage() == null || !e.getMessage().contains("asking a region for a chunk out of bound")) {
                throw e;
            }
        }

        ChunkPos chunkPos = chunk.getPos();
        RandomSource rand = RandomSource.create(level.getSeed() ^ (chunkPos.x * 341873128712L + chunkPos.z * 132897987541L));
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();

        // Custom RWG2 procedural trees & rocky forest outcrops
        RwgTrees.populateChunk(level, chunkPos, rwgBiomeSource, seaLevel, rand);

        // Cobblestone boulders (GT:NH 2.9 SettingsConfig.enableCobblestoneBoulders)
        if (Rwg2Config.enableCobblestoneBoulders && rand.nextInt(14) == 0) {
            int bx = minX + 4 + rand.nextInt(8);
            int bz = minZ + 4 + rand.nextInt(8);
            int by = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz);
            if (by > seaLevel + 1) {
                placeBoulder(level, new BlockPos(bx, by, bz), rand);
            }
        }

        // Underground water lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLakes)
        if (Rwg2Config.generateUndergroundLakes && rand.nextInt(12) == 0) {
            int lx = minX + 4 + rand.nextInt(8);
            int lz = minZ + 4 + rand.nextInt(8);
            int ly = 12 + rand.nextInt(36);
            placeSmallPocket(level, new BlockPos(lx, ly, lz), WATER, rand);
        }

        // Underground lava lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLavaLakes)
        if (Rwg2Config.generateUndergroundLavaLakes && rand.nextInt(18) == 0) {
            int lx = minX + 4 + rand.nextInt(8);
            int lz = minZ + 4 + rand.nextInt(8);
            int ly = -48 + rand.nextInt(44);
            placeSmallPocket(level, new BlockPos(lx, ly, lz), LAVA, rand);
        }

        // Extra emeralds in mountain biomes (GT:NH 2.9 SettingsConfig.generateEmeralds)
        if (Rwg2Config.generateEmeralds) {
            Holder<Biome> centerBiome = rwgBiomeSource.getBiomeAtBlock(minX + 8, minZ + 8);
            if (centerBiome.is(Biomes.JAGGED_PEAKS) || centerBiome.is(Biomes.STONY_PEAKS) || centerBiome.is(Biomes.WINDSWEPT_HILLS)) {
                int count = 3 + rand.nextInt(5);
                for (int i = 0; i < count; i++) {
                    int ex = minX + rand.nextInt(16);
                    int ez = minZ + rand.nextInt(16);
                    int ey = 4 + rand.nextInt(48);
                    BlockPos ePos = new BlockPos(ex, ey, ez);
                    if (level.getBlockState(ePos).is(Blocks.STONE)) {
                        level.setBlock(ePos, Blocks.EMERALD_ORE.defaultBlockState(), 2);
                    }
                }
            }
        }
    }

    private void placeBoulder(WorldGenLevel level, BlockPos center, RandomSource rand) {
        int radius = 1 + rand.nextInt(2);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -1; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= radius * radius + rand.nextInt(2)) {
                        p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                        BlockState cur = level.getBlockState(p);
                        if (cur.isAir() || cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.DIRT)) {
                            BlockState boulderBlock = rand.nextInt(3) == 0
                                    ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                                    : Blocks.COBBLESTONE.defaultBlockState();
                            level.setBlock(p, boulderBlock, 2);
                        }
                    }
                }
            }
        }
    }

    private void placeSmallPocket(WorldGenLevel level, BlockPos center, BlockState fluid, RandomSource rand) {
        int rx = 2 + rand.nextInt(2);
        int rz = 2 + rand.nextInt(2);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -rx; dx <= rx; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -rz; dz <= rz; dz++) {
                    if ((dx * dx) / (float) (rx * rx) + (dz * dz) / (float) (rz * rz) + (dy * dy) <= 1.0f) {
                        p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                        if (!level.getBlockState(p).isAir()) {
                            level.setBlock(p, dy > 0 ? Blocks.AIR.defaultBlockState() : fluid, 2);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void createStructures(
            RegistryAccess registries,
            ChunkGeneratorStructureState structureState,
            StructureManager structureManager,
            ChunkAccess chunk,
            StructureTemplateManager templateManager) {
        super.createStructures(registries, structureState, structureManager, chunk, templateManager);

        Registry<Structure> structureRegistry = registries.registryOrThrow(Registries.STRUCTURE);
        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (starts.isEmpty()) return;

        int seaLevel = getSeaLevel();
        ChunkPos chunkPos = chunk.getPos();
        int centerX = chunkPos.getMiddleBlockX();
        int centerZ = chunkPos.getMiddleBlockZ();

        for (Map.Entry<Structure, StructureStart> entry : List.copyOf(starts.entrySet())) {
            Structure structure = entry.getKey();
            StructureStart start = entry.getValue();
            if (start == null || !start.isValid()) continue;

            Holder<Structure> holder = structureRegistry.wrapAsHolder(structure);
            ResourceLocation id = structureRegistry.getKey(structure);
            boolean isVillage = holder.is(StructureTags.VILLAGE)
                    || (id != null && id.getPath().contains("village"));
            boolean isMineshaft = holder.is(StructureTags.MINESHAFT)
                    || (id != null && id.getPath().contains("mineshaft"));
            boolean isOutpost = id != null
                    && (id.getPath().equals("pillager_outpost")
                    || id.getPath().contains("pillager_outpost")
                    || id.getPath().endsWith("_outpost"));

            if (isMineshaft && !Rwg2Config.generateMineshafts) {
                chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                continue;
            }

            if (isVillage) {
                if (!Rwg2Config.generateVillages || !isFlatDryGroundForVillage(centerX, centerZ, seaLevel)) {
                    chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                }
            } else if (isOutpost) {
                if (!isSuitableGroundForOutpost(centerX, centerZ, seaLevel)
                        || !StructureTerrainBlender.areOutpostPiecesGrounded(
                                start, (x, z) -> computeHeight(x, z, seaLevel), seaLevel)) {
                    chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                }
            }
        }
    }

    private int effectiveNeighborHeight(
            int wx,
            int wz,
            int minY,
            int maxY,
            int seaLevel,
            List<StructureTerrainBlender.FootprintRegion> structureRegions) {
        int baseH = Math.max(minY + 5, Math.min(maxY - 4, computeHeight(wx, wz, seaLevel)));
        if (structureRegions.isEmpty()) {
            return baseH;
        }
        return StructureTerrainBlender.blendColumn(wx, wz, baseH, minY, maxY, structureRegions).surfaceY();
    }

    private boolean isSuitableGroundForOutpost(int centerX, int centerZ, int seaLevel) {
        ContinentalNoise continents = rwgBiomeSource.getContinents();
        int coreMinH = Integer.MAX_VALUE;
        int coreMaxH = Integer.MIN_VALUE;
        int fullMinH = Integer.MAX_VALUE;
        int fullMaxH = Integer.MIN_VALUE;

        // Allow hills and mountain plateaus, but keep outposts out of rivers, oceans, and sheer cliffs.
        for (int dx = -20; dx <= 20; dx += 10) {
            for (int dz = -20; dz <= 20; dz += 10) {
                int sx = centerX + dx;
                int sz = centerZ + dz;
                if (continents != null) {
                    float coastDist = continents.getValue(
                            sx + Rwg2Config.landmassOffsetX,
                            sz + Rwg2Config.landmassOffsetZ);
                    if (coastDist < 24.0f) {
                        return false;
                    }
                }
                int h = computeHeight(sx, sz, seaLevel);
                if (h < seaLevel + 1) {
                    return false;
                }
                if (h < fullMinH) fullMinH = h;
                if (h > fullMaxH) fullMaxH = h;
                if (fullMaxH - fullMinH > 16) {
                    return false;
                }
                if (Math.abs(dx) <= 10 && Math.abs(dz) <= 10) {
                    if (h < coreMinH) coreMinH = h;
                    if (h > coreMaxH) coreMaxH = h;
                    if (coreMaxH - coreMinH > 9) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean isFlatDryGroundForVillage(int centerX, int centerZ, int seaLevel) {
        ContinentalNoise continents = rwgBiomeSource.getContinents();
        int minH = Integer.MAX_VALUE;
        int maxH = Integer.MIN_VALUE;

        // Sample a 5x5 grid covering a 96x96 area around the village origin
        for (int dx = -48; dx <= 48; dx += 24) {
            for (int dz = -48; dz <= 48; dz += 24) {
                int sx = centerX + dx;
                int sz = centerZ + dz;
                if (continents != null) {
                    float coastDist = continents.getValue(
                            sx + Rwg2Config.landmassOffsetX,
                            sz + Rwg2Config.landmassOffsetZ);
                    if (coastDist < 48.0f) {
                        return false;
                    }
                }
                int h = computeHeight(sx, sz, seaLevel);
                if (h < seaLevel + 2) {
                    return false;
                }
                if (h < minH) minH = h;
                if (h > maxH) maxH = h;
                if (maxH - minH > 6) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public int getSeaLevel() {
        return settings.value().seaLevel();
    }

    @Override
    public int getMinY() {
        return settings.value().noiseSettings().minY();
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor level, RandomState randomState) {
        int surfaceY = computeHeight(x, z, getSeaLevel());
        if (types == Heightmap.Types.WORLD_SURFACE_WG || types == Heightmap.Types.WORLD_SURFACE) {
            return Math.max(surfaceY, getSeaLevel());
        }
        return surfaceY;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        int minY = getMinY();
        int height = getGenDepth();
        int seaLevel = getSeaLevel();
        int surfaceY = computeHeight(x, z, seaLevel);
        BlockState[] states = new BlockState[height];
        for (int i = 0; i < height; i++) {
            int y = minY + i;
            if (y <= surfaceY) {
                states[i] = y < 0 ? DEEPSLATE : STONE;
            } else if (y <= seaLevel) {
                states[i] = WATER;
            } else {
                states[i] = Blocks.AIR.defaultBlockState();
            }
        }
        return new NoiseColumn(minY, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
        info.add("RWG2 (1.20.1 Forge) | Continental=" + rwgBiomeSource.isContinental());
        ContinentalNoise continents = rwgBiomeSource.getContinents();
        if (continents != null) {
            float dist = continents.getValue(pos.getX() + Rwg2Config.landmassOffsetX, pos.getZ() + Rwg2Config.landmassOffsetZ);
            info.add(String.format("RWG2 Coast Distance: %.1f", dist));
        }
    }

    private boolean isNearVolcano(int wx, int wz) {
        ContinentalNoise continents = rwgBiomeSource.getContinents();
        if (continents == null) return false;
        long packed = continents.getVolcanoCoordinates(
                wx + Rwg2Config.landmassOffsetX,
                wz + Rwg2Config.landmassOffsetZ);
        if (packed == Long.MIN_VALUE) return false;
        float vx = ContinentalNoise.unpackVolcanoX(packed);
        float vz = ContinentalNoise.unpackVolcanoY(packed);
        double dx = (wx + Rwg2Config.landmassOffsetX) - vx;
        double dz = (wz + Rwg2Config.landmassOffsetZ) - vz;
        return dx * dx + dz * dz < ContinentalNoise.VOLCANO_RADIUS * ContinentalNoise.VOLCANO_RADIUS;
    }

    private int computeHeight(int wx, int wz, int seaLevel) {
        return RwgTerrain.computeHeight(
                rwgBiomeSource.getTerrainNoise(),
                rwgBiomeSource.getContinents(),
                wx,
                wz,
                seaLevel,
                rwgBiomeSource.flatness(wx, wz),
                rwgBiomeSource.getClimateTemp(wx, wz),
                rwgBiomeSource.getClimateRain(wx, wz)
        );
    }
}
