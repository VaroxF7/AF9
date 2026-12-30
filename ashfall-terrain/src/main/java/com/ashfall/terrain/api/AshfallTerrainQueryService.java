package com.ashfall.terrain.api;

import java.util.concurrent.ConcurrentHashMap;

import com.ashfall.terrain.hydrology.WatershedGraph;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;
import com.ashfall.terrain.worldgen.AshfallRockLayers;
import com.ashfall.terrain.worldgen.AshfallTerrain;

/**
 * Lock-free, thread-safe analytical implementation of {@link ITerrainQueryApi}.
 *
 * <p>Backed by immutable per-seed {@link SeedContext} objects cached in a {@link ConcurrentHashMap}
 * plus {@link WatershedGraph}'s lock-free macro-tile cache, allowing {@code ashfall-lod} and
 * {@code ashfall-seasons} to query elevation, biomes, rock strata, and hydrology across arbitrary
 * worker threads with zero chunk locking or main-thread stalls.
 */
public final class AshfallTerrainQueryService implements ITerrainQueryApi {

    public static final AshfallTerrainQueryService INSTANCE = new AshfallTerrainQueryService();

    private static final ConcurrentHashMap<Long, SeedContext> SEED_CONTEXTS = new ConcurrentHashMap<>();

    private AshfallTerrainQueryService() {}

    private static SeedContext contextFor(long seed) {
        return SEED_CONTEXTS.computeIfAbsent(seed, SeedContext::new);
    }

    @Override
    public int sampleHeight(long seed, int blockX, int blockZ, int seaLevel) {
        SeedContext ctx = contextFor(seed);
        return AshfallTerrain.computeHeight(ctx.terrainNoise, ctx.continents, blockX, blockZ, seaLevel);
    }

    @Override
    public ColumnSample sampleColumn(long seed, int blockX, int blockZ, int seaLevel) {
        SeedContext ctx = contextFor(seed);
        return sampleColumnInternal(ctx, seed, blockX, blockZ, seaLevel);
    }

    @Override
    public GridSample sampleGrid(long seed, int originBlockX, int originBlockZ, int step, int sizeX, int sizeZ, int seaLevel) {
        if (step <= 0 || sizeX <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException("step, sizeX, and sizeZ must be positive");
        }
        SeedContext ctx = contextFor(seed);
        int total = sizeX * sizeZ;
        int[] surfaceY = new int[total];
        int[] waterSurfaceY = new int[total];
        String[] biomeIds = new String[total];
        String[] surfaceRockIds = new String[total];
        String[] topBlockIds = new String[total];
        byte[] hydrologyKinds = new byte[total];
        byte[] flowDirs = new byte[total];
        int[] hydrologyBedY = new int[total];
        float[] discharge = new float[total];

        for (int gz = 0; gz < sizeZ; gz++) {
            int wz = originBlockZ + gz * step;
            int row = gz * sizeX;
            for (int gx = 0; gx < sizeX; gx++) {
                int wx = originBlockX + gx * step;
                ColumnSample col = sampleColumnInternal(ctx, seed, wx, wz, seaLevel);
                int idx = row + gx;
                surfaceY[idx] = col.surfaceY();
                waterSurfaceY[idx] = col.waterSurfaceY();
                biomeIds[idx] = col.biomeId();
                surfaceRockIds[idx] = col.surfaceRockId();
                topBlockIds[idx] = col.topBlockId();
                HydrologySample h = col.hydrology();
                hydrologyKinds[idx] = h.kind().code();
                flowDirs[idx] = h.flowDirIndex();
                hydrologyBedY[idx] = h.bedY();
                discharge[idx] = h.discharge();
            }
        }

        return new GridSample(
                originBlockX, originBlockZ, step, sizeX, sizeZ,
                surfaceY, waterSurfaceY, biomeIds, surfaceRockIds, topBlockIds,
                hydrologyKinds, flowDirs, hydrologyBedY, discharge);
    }

    @Override
    public HydrologySample sampleHydrology(long seed, int blockX, int blockZ, int seaLevel) {
        return WatershedGraph.sampleBlock(seed, blockX, blockZ, seaLevel);
    }

    @Override
    public String sampleRockLayer(long seed, int blockX, int blockY, int blockZ) {
        if (blockY < 0) {
            return "minecraft:deepslate";
        }
        SeedContext ctx = contextFor(seed);
        String rock = AshfallRockLayers.rockIdAt(ctx.terrainNoise, blockX, blockY, blockZ);
        return rock == null ? "minecraft:stone" : (AshfallTerrainApi.MOD_ID + ":" + rock);
    }

    private static ColumnSample sampleColumnInternal(SeedContext ctx, long seed, int wx, int wz, int seaLevel) {
        int h = AshfallTerrain.computeHeight(ctx.terrainNoise, ctx.continents, wx, wz, seaLevel);
        int hX = AshfallTerrain.computeHeight(ctx.terrainNoise, ctx.continents, wx + 2, wz, seaLevel);
        int hZ = AshfallTerrain.computeHeight(ctx.terrainNoise, ctx.continents, wx, wz + 2, seaLevel);
        float slope = (float) Math.hypot((hX - h) * 0.5f, (hZ - h) * 0.5f);

        float mountain = AshfallTerrain.mountainMask(ctx.terrainNoise, wx, wz);
        float temp = sampleTemperature(ctx.climateNoise, wx, wz, h, seaLevel);
        float humidity = sampleHumidity(ctx.climateNoise, wx, wz);

        HydrologySample hydro = WatershedGraph.sampleBlock(seed, wx, wz, seaLevel);
        int effectiveSurfaceY = h;
        int waterY = Integer.MIN_VALUE;

        if (h < seaLevel) {
            waterY = seaLevel;
        } else if (hydro.hasWater()) {
            waterY = hydro.waterSurfaceY();
            effectiveSurfaceY = Math.min(h, hydro.bedY());
        } else if (AshfallTerrain.riverChannel(ctx.terrainNoise, wx, wz) > 0.5f && h <= seaLevel + 1) {
            waterY = seaLevel;
        }

        String biomeId = resolveAnalyticalBiome(ctx, wx, wz, h, seaLevel, temp, humidity, mountain);
        String rockId = h < 0 ? "minecraft:deepslate" : resolveRockId(ctx.terrainNoise, wx, h, wz);
        String topBlock;
        String subBlock;

        if (h < seaLevel - 2) {
            topBlock = temp < -0.25f ? "minecraft:gravel" : "minecraft:sand";
            subBlock = "minecraft:gravel";
        } else if (h <= seaLevel + 2 && mountain < 0.15f) {
            topBlock = temp < -0.35f ? "minecraft:snow_block" : "minecraft:sand";
            subBlock = "minecraft:sandstone";
        } else if (slope > 2.2f || h > seaLevel + 115) {
            topBlock = temp < -0.1f && slope < 2.8f ? "minecraft:snow_block" : rockId;
            subBlock = rockId;
        } else if (biomeId.contains("badlands")) {
            topBlock = "minecraft:terracotta";
            subBlock = "minecraft:red_sandstone";
        } else if (biomeId.contains("desert")) {
            topBlock = "minecraft:sand";
            subBlock = "minecraft:sandstone";
        } else if (temp < -0.30f || h > seaLevel + 92) {
            topBlock = "minecraft:snow_block";
            subBlock = "minecraft:dirt";
        } else {
            topBlock = "minecraft:grass_block";
            subBlock = "minecraft:dirt";
        }

        return new ColumnSample(
                wx, wz, effectiveSurfaceY, waterY,
                biomeId, rockId, topBlock, subBlock,
                temp, humidity, mountain, slope, hydro);
    }

    private static String resolveRockId(NoiseGenerator noise, int wx, int y, int wz) {
        String rock = AshfallRockLayers.rockIdAt(noise, wx, y, wz);
        return rock == null ? "minecraft:stone" : (AshfallTerrainApi.MOD_ID + ":" + rock);
    }

    private static float sampleTemperature(NoiseGenerator climateNoise, int wx, int wz, int surfaceY, int seaLevel) {
        float base = climateNoise.noise2(wx / 1800.0f + 13.0f, wz / 1800.0f - 29.0f) * 0.75f
                + climateNoise.noise2(wx / 520.0f - 41.0f, wz / 520.0f + 71.0f) * 0.25f;
        float altitudeLapse = Math.max(0.0f, (surfaceY - seaLevel) / 140.0f) * 0.55f;
        return Math.max(-1.0f, Math.min(1.0f, base - altitudeLapse));
    }

    private static float sampleHumidity(NoiseGenerator climateNoise, int wx, int wz) {
        float h = climateNoise.noise2(wx / 1600.0f - 103.0f, wz / 1600.0f + 211.0f) * 0.75f
                + climateNoise.noise2(wx / 480.0f + 59.0f, wz / 480.0f - 83.0f) * 0.25f;
        return Math.max(-1.0f, Math.min(1.0f, h));
    }

    private static String resolveAnalyticalBiome(
            SeedContext ctx, int wx, int wz, int h, int seaLevel, float temp, float humidity, float mountain) {
        if (h < seaLevel - 14) {
            if (temp < -0.35f) return "minecraft:deep_frozen_ocean";
            if (temp < -0.05f) return "minecraft:deep_cold_ocean";
            if (temp > 0.35f) return "minecraft:deep_lukewarm_ocean";
            return "minecraft:deep_ocean";
        }
        if (h < seaLevel) {
            if (temp < -0.35f) return "minecraft:frozen_ocean";
            if (temp < -0.05f) return "minecraft:cold_ocean";
            if (temp > 0.45f) return "minecraft:warm_ocean";
            if (temp > 0.20f) return "minecraft:lukewarm_ocean";
            return "minecraft:ocean";
        }
        if (AshfallTerrain.riverChannel(ctx.terrainNoise, wx, wz) > 0.5f && h <= seaLevel + 1) {
            return temp < -0.30f ? "minecraft:frozen_river" : "minecraft:river";
        }
        if (h <= seaLevel + 2 && mountain < 0.15f) {
            return temp < -0.30f ? "minecraft:snowy_beach" : "minecraft:beach";
        }
        if (mountain > 0.55f || h > seaLevel + 85) {
            if (temp < -0.20f) return "ashfall_terrain:emerald_mountains";
            if (temp < 0.15f) return "minecraft:jagged_peaks";
            return "minecraft:stony_peaks";
        }
        if (AshfallTerrain.canyonMask(ctx.terrainNoise, wx, wz, temp) > 0.35f) {
            return "minecraft:badlands";
        }
        if (temp < -0.35f) {
            return humidity > 0.1f ? "minecraft:snowy_taiga" : "minecraft:snowy_plains";
        }
        if (temp < -0.05f) {
            return humidity > 0.0f ? "minecraft:taiga" : "minecraft:windswept_hills";
        }
        if (temp > 0.35f) {
            if (humidity < -0.25f) return "minecraft:desert";
            if (humidity < 0.15f) return "minecraft:savanna";
            return "minecraft:jungle";
        }
        if (humidity > 0.35f) return "minecraft:swamp";
        if (humidity > 0.05f) return "minecraft:forest";
        return "minecraft:plains";
    }

    private static final class SeedContext {
        final NoiseGenerator terrainNoise;
        final NoiseGenerator climateNoise;
        final ContinentalNoise continents;

        SeedContext(long seed) {
            this.terrainNoise = new OpenSimplexNoise(seed);
            this.climateNoise = new OpenSimplexNoise(seed ^ 0x517CC1B727220A95L);
            this.continents = new ContinentalNoise(seed);
        }
    }
}
