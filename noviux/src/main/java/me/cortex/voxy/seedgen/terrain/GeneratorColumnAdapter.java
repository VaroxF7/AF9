package me.cortex.voxy.seedgen.terrain;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Universal coarse {@link TileGenerator} fallback powered directly by any {@link ServerLevel}'s
 * {@link ChunkGenerator} ({@code getBaseHeight} / {@code getBaseColumn} / {@link BiomeSource}).
 *
 * <p>Used exclusively to supply distant coarse horizon LODs ({@code levels 5..15} via {@code CoarseFill})
 * for custom non-{@code NoiseBasedChunkGenerator} dimensions or terrain mods that lack an analytical
 * {@code WorldBasis} model, while near-to-mid LODs ({@code levels 0..4}) use {@code RealChunkPipeline}.</p>
 */
public final class GeneratorColumnAdapter implements TileGenerator {
    private static final int COARSE_CHUNK_THRESHOLD = 16;

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final BiomeSource biomeSource;
    private final RandomState randomState;
    private final long seed;
    private final int minY;
    private final int maxY;
    private final int seaLevel;
    private final boolean hasSkyLight;
    private final boolean isEndLike;
    private final boolean ultraWarm;

    private final BlockState grassBlock = Blocks.GRASS_BLOCK.defaultBlockState();
    private final BlockState dirtBlock = Blocks.DIRT.defaultBlockState();
    private final BlockState sandBlock = Blocks.SAND.defaultBlockState();
    private final BlockState snowBlock = Blocks.SNOW_BLOCK.defaultBlockState();
    private final BlockState stoneBlock = Blocks.STONE.defaultBlockState();
    private final BlockState deepslateBlock = Blocks.DEEPSLATE.defaultBlockState();
    private final BlockState waterBlock = Blocks.WATER.defaultBlockState();
    private final BlockState lavaBlock = Blocks.LAVA.defaultBlockState();
    private final BlockState netherrackBlock = Blocks.NETHERRACK.defaultBlockState();
    private final BlockState endStoneBlock = Blocks.END_STONE.defaultBlockState();

    private final ThreadLocal<ColumnSpans> tlSpans;
    private final Holder<Biome> fallbackBiome;

    public GeneratorColumnAdapter(ServerLevel level) {
        this.level = level;
        this.generator = level.getChunkSource().getGenerator();
        this.biomeSource = this.generator.getBiomeSource();
        this.randomState = level.getChunkSource().randomState();
        this.seed = level.getSeed();
        this.minY = level.getMinBuildHeight();
        this.maxY = level.getMaxBuildHeight() - 1;
        this.seaLevel = this.generator.getSeaLevel();
        this.hasSkyLight = level.dimensionType().hasSkyLight();
        this.ultraWarm = level.dimensionType().ultraWarm();
        this.isEndLike = !this.hasSkyLight && !this.ultraWarm;

        var biomeRegistry = level.registryAccess().registryOrThrow(Registries.BIOME);
        this.fallbackBiome = biomeRegistry.holders().findFirst().orElseThrow();
        int maxExclusive = level.getMaxBuildHeight();
        int defaultSky = this.hasSkyLight ? 15 : 0;
        this.tlSpans = ThreadLocal.withInitial(() -> new ColumnSpans(0, defaultSky, maxExclusive));
    }

    @Override
    public long seed() {
        return seed;
    }

    @Override
    public int minY() {
        return minY;
    }

    @Override
    public int maxY() {
        return maxY;
    }

    @Override
    public boolean buildTile(
            int startBlockX,
            int startBlockZ,
            int blocksAcross,
            int stride,
            TerrainSettings settings,
            SeedTerrain.ColumnSink sink) {
        ColumnSpans spans = tlSpans.get();

        if (stride > COARSE_CHUNK_THRESHOLD) {
            for (int dx = 0; dx < blocksAcross; dx += stride) {
                int wx = startBlockX + dx;
                for (int dz = 0; dz < blocksAcross; dz += stride) {
                    int wz = startBlockZ + dz;
                    spans.clear();
                    emitColumn(spans, wx, wz);
                    sink.column(wx, wz, stride, spans);
                }
            }
            return true;
        }

        int cx0 = startBlockX >> 4;
        int cz0 = startBlockZ >> 4;
        int chunksAcross = Math.max(1, blocksAcross >> 4);
        for (int cz = cz0; cz < cz0 + chunksAcross; cz++) {
            for (int cx = cx0; cx < cx0 + chunksAcross; cx++) {
                if (!sink.wantsChunk(cx, cz)) {
                    continue;
                }
                int bx0 = cx << 4;
                int bz0 = cz << 4;
                for (int dx = 0; dx < 16; dx += stride) {
                    for (int dz = 0; dz < 16; dz += stride) {
                        int wx = bx0 + dx;
                        int wz = bz0 + dz;
                        spans.clear();
                        emitColumn(spans, wx, wz);
                        sink.column(wx, wz, stride, spans);
                    }
                }
                sink.chunkFinished(cx, cz);
            }
        }
        return true;
    }

    private void emitColumn(ColumnSpans spans, int wx, int wz) {
        int surfaceTop = generator.getBaseHeight(wx, wz, Heightmap.Types.OCEAN_FLOOR_WG, level, randomState);
        int worldSurfaceTop = generator.getBaseHeight(wx, wz, Heightmap.Types.WORLD_SURFACE_WG, level, randomState);

        int sampleY = Math.max(minY, Math.min(maxY, surfaceTop - 1));
        Holder<Biome> biome = sampleBiome(wx, sampleY, wz);

        int stoneCeiling = Math.min(surfaceTop, maxY + 1);
        if (stoneCeiling > minY) {
            BlockState deepFill = ultraWarm ? netherrackBlock : (isEndLike ? endStoneBlock : deepslateBlock);
            BlockState upperFill = ultraWarm ? netherrackBlock : (isEndLike ? endStoneBlock : stoneBlock);
            BlockState topState = pickSurfaceState(wx, wz, surfaceTop - 1, biome, upperFill);

            int topSurfaceStart = Math.max(minY, stoneCeiling - 1);
            int subSurfaceStart = Math.max(minY, topSurfaceStart - 3);
            int midSplit = Math.min(subSurfaceStart, 0);

            if (midSplit > minY) {
                spans.add(minY, midSplit, deepFill, biome, 0, 0);
            }
            if (subSurfaceStart > Math.max(minY, midSplit)) {
                spans.add(Math.max(minY, midSplit), subSurfaceStart, upperFill, biome, 0, 0);
            }
            if (topSurfaceStart > subSurfaceStart) {
                BlockState subState = (!ultraWarm && !isEndLike && topState == grassBlock) ? dirtBlock : topState;
                spans.add(subSurfaceStart, topSurfaceStart, subState, biome, 0, 0);
            }
            spans.add(topSurfaceStart, stoneCeiling, topState, biome, 0, hasSkyLight ? 15 : 0);
        }

        // Fill oceans / rivers when WORLD_SURFACE sits above OCEAN_FLOOR or below sea level (never over void).
        int fluidTop = (stoneCeiling > minY)
                ? Math.max(worldSurfaceTop, !isEndLike ? seaLevel : minY)
                : worldSurfaceTop;
        if (fluidTop > stoneCeiling) {
            BlockState fluid = ultraWarm ? lavaBlock : waterBlock;
            int blockLight = ultraWarm ? 15 : 0;
            spans.add(stoneCeiling, Math.min(fluidTop, maxY + 1), fluid, biome, blockLight, hasSkyLight ? 15 : 0);
        }
    }

    private Holder<Biome> sampleBiome(int wx, int wy, int wz) {
        try {
            Holder<Biome> b = biomeSource.getNoiseBiome(
                    QuartPos.fromBlock(wx),
                    QuartPos.fromBlock(wy),
                    QuartPos.fromBlock(wz),
                    randomState.sampler()
            );
            return b != null ? b : fallbackBiome;
        } catch (Throwable ignored) {
            return fallbackBiome;
        }
    }

    private BlockState pickSurfaceState(int wx, int wz, int topY, Holder<Biome> biome, BlockState fallbackStone) {
        if (ultraWarm || isEndLike) {
            return fallbackStone;
        }
        try {
            NoiseColumn col = generator.getBaseColumn(wx, wz, level, randomState);
            BlockState sampled = col.getBlock(topY);
            if (!sampled.isAir() && sampled.getFluidState().isEmpty() && !sampled.is(Blocks.STONE) && !sampled.is(Blocks.DEEPSLATE)) {
                return sampled;
            }
        } catch (Throwable ignored) {
        }

        if (topY < seaLevel - 1) {
            return sandBlock;
        }
        ResourceLocation key = biome.unwrapKey().map(k -> k.location()).orElse(null);
        if (key != null) {
            String path = key.getPath();
            if (path.contains("desert") || path.contains("beach") || path.contains("badlands")) {
                return sandBlock;
            }
            if (path.contains("snow") || path.contains("frozen") || path.contains("ice") || path.contains("peaks")) {
                return snowBlock;
            }
            if (path.contains("ocean") || path.contains("river")) {
                return sandBlock;
            }
        }
        float temp = biome.value().getBaseTemperature();
        if (temp < 0.15f) {
            return snowBlock;
        }
        if (temp >= 1.5f) {
            return sandBlock;
        }
        return grassBlock;
    }
}
