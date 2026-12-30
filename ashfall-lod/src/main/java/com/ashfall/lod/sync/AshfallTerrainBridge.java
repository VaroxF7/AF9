package com.ashfall.lod.sync;

import com.ashfall.lod.api.TerrainColumnSampler;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.ToIntFunction;

/**
 * Soft reflection bridge connecting {@code ashfall-lod}'s {@link TerrainColumnSampler} to
 * {@code ashfall-terrain}'s {@code com.ashfall.terrain.api.ITerrainQueryApi} via
 * {@code com.ashfall.terrain.api.TerrainQueryRegistry.get()}.
 *
 * <p>Uses exact method and record-component contracts agreed with {@code @terrain} (#11):
 * <ul>
 *   <li>{@code sampleColumn(long seed, int blockX, int blockZ, int seaLevel)}</li>
 *   <li>{@code sampleGrid(long seed, int originBlockX, int originBlockZ, int step, int sizeX, int sizeZ, int seaLevel)}</li>
 *   <li>{@code GridSample} primitive arrays: {@code surfaceY}, {@code waterSurfaceY}, {@code biomeIds},
 *       {@code surfaceRockIds}, {@code topBlockIds}, {@code hydrologyKinds}, {@code flowDirs},
 *       {@code hydrologyBedY}, {@code discharge}.</li>
 * </ul>
 */
public final class AshfallTerrainBridge implements TerrainColumnSampler {

    public static final String REGISTRY_CLASS = "com.ashfall.terrain.api.TerrainQueryRegistry";
    public static final int DEFAULT_SEA_LEVEL = 63;

    // HydrologyKind ordinals per #11: 0=NONE, 1=STREAM, 2=RIVER, 3=ALPINE_LAKE, 4=WATERFALL
    private static final byte HYDRO_NONE = 0;
    private static final byte HYDRO_WATERFALL = 4;

    private final Object terrainApiInstance;
    private final Method sampleColumnMethod;
    private final Method sampleGridMethod;
    private final ToIntFunction<String> blockModelLookup;
    private final ToIntFunction<String> biomeIdLookup;
    private final int waterModelId;
    private final int defaultStoneModelId;
    private final int seaLevel;

    public AshfallTerrainBridge(
            Object terrainApiInstance,
            ToIntFunction<String> blockModelLookup,
            ToIntFunction<String> biomeIdLookup,
            int waterModelId,
            int defaultStoneModelId,
            int seaLevel
    ) throws ReflectiveOperationException {
        this.terrainApiInstance = terrainApiInstance;
        Class<?> apiClass = terrainApiInstance.getClass();
        this.sampleColumnMethod = apiClass.getMethod("sampleColumn", long.class, int.class, int.class, int.class);
        this.sampleGridMethod = apiClass.getMethod(
                "sampleGrid", long.class, int.class, int.class, int.class, int.class, int.class, int.class);
        this.blockModelLookup = blockModelLookup;
        this.biomeIdLookup = biomeIdLookup;
        this.waterModelId = waterModelId;
        this.defaultStoneModelId = defaultStoneModelId;
        this.seaLevel = seaLevel;
    }

    /**
     * Attempts to discover {@code ashfall-terrain}'s {@code ITerrainQueryApi} at runtime via
     * {@code TerrainQueryRegistry.get()}. Returns {@link Optional#empty()} if {@code ashfall-terrain}
     * is not installed.
     */
    public static Optional<AshfallTerrainBridge> discover(
            ToIntFunction<String> blockModelLookup,
            ToIntFunction<String> biomeIdLookup,
            int waterModelId,
            int defaultStoneModelId
    ) {
        try {
            Class<?> registryClass = Class.forName(REGISTRY_CLASS);
            Method getMethod = registryClass.getMethod("get");
            Object result = getMethod.invoke(null);
            Object apiInstance = (result instanceof Optional<?> opt) ? opt.orElse(null) : result;
            if (apiInstance == null) {
                return Optional.empty();
            }
            return Optional.of(new AshfallTerrainBridge(
                    apiInstance, blockModelLookup, biomeIdLookup,
                    waterModelId, defaultStoneModelId, DEFAULT_SEA_LEVEL
            ));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    @Override
    public ColumnSample sampleColumn(String dimensionId, long worldSeed, int blockX, int blockZ) {
        try {
            Object col = sampleColumnMethod.invoke(terrainApiInstance, worldSeed, blockX, blockZ, seaLevel);
            Class<?> c = col.getClass();
            int surfaceY = (int) c.getMethod("surfaceY").invoke(col);
            int waterY = (int) c.getMethod("waterSurfaceY").invoke(col);
            String biomeId = (String) c.getMethod("biomeId").invoke(col);
            String topBlock = (String) c.getMethod("topBlockId").invoke(col);
            String subBlock = (String) c.getMethod("subsurfaceBlockId").invoke(col);
            String rockId = (String) c.getMethod("surfaceRockId").invoke(col);

            Object hydro = c.getMethod("hydrology").invoke(col);
            boolean isStreamOrLake = false;
            boolean isCascade = false;
            if (hydro != null) {
                Object kind = hydro.getClass().getMethod("kind").invoke(hydro);
                int ordinal = (kind instanceof Enum<?> e) ? e.ordinal() : 0;
                isStreamOrLake = ordinal != HYDRO_NONE;
                isCascade = (boolean) hydro.getClass().getMethod("cascade").invoke(hydro) || ordinal == HYDRO_WATERFALL;
            }

            int effWaterY = (waterY == Integer.MIN_VALUE) ? surfaceY : waterY;
            return new ColumnSample(
                    surfaceY,
                    seaLevel,
                    effWaterY,
                    isStreamOrLake,
                    isCascade,
                    resolveModel(topBlock, defaultStoneModelId),
                    resolveModel(subBlock, defaultStoneModelId),
                    resolveModel(rockId, defaultStoneModelId),
                    effWaterY > surfaceY ? waterModelId : 0,
                    biomeIdLookup.applyAsInt(biomeId == null ? "minecraft:plains" : biomeId),
                    15
            );
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to invoke ITerrainQueryApi.sampleColumn", e);
        }
    }

    @Override
    public ColumnSample[] sampleGrid(
            String dimensionId,
            long worldSeed,
            int originBlockX,
            int originBlockZ,
            int width,
            int depth,
            int stepBlocks
    ) {
        try {
            Object grid = sampleGridMethod.invoke(
                    terrainApiInstance, worldSeed, originBlockX, originBlockZ, stepBlocks, width, depth, seaLevel);
            Class<?> g = grid.getClass();
            int[] surfaceYs = (int[]) g.getMethod("surfaceY").invoke(grid);
            int[] waterYs = (int[]) g.getMethod("waterSurfaceY").invoke(grid);
            String[] biomeIds = (String[]) g.getMethod("biomeIds").invoke(grid);
            String[] rockIds = (String[]) g.getMethod("surfaceRockIds").invoke(grid);
            String[] topBlockIds = (String[]) g.getMethod("topBlockIds").invoke(grid);
            byte[] hydroKinds = (byte[]) g.getMethod("hydrologyKinds").invoke(grid);

            int total = width * depth;
            ColumnSample[] out = new ColumnSample[total];
            for (int i = 0; i < total; i++) {
                int sy = surfaceYs[i];
                int wy = waterYs[i] == Integer.MIN_VALUE ? sy : waterYs[i];
                byte hk = hydroKinds[i];
                boolean streamOrLake = hk != HYDRO_NONE;
                boolean cascade = hk == HYDRO_WATERFALL;
                int topModel = resolveModel(topBlockIds[i], defaultStoneModelId);
                int rockModel = resolveModel(rockIds[i], defaultStoneModelId);
                out[i] = new ColumnSample(
                        sy,
                        seaLevel,
                        wy,
                        streamOrLake,
                        cascade,
                        topModel,
                        rockModel,
                        rockModel,
                        wy > sy ? waterModelId : 0,
                        biomeIdLookup.applyAsInt(biomeIds[i] == null ? "minecraft:plains" : biomeIds[i]),
                        15
                );
            }
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to invoke ITerrainQueryApi.sampleGrid", e);
        }
    }

    private int resolveModel(String blockId, int fallback) {
        if (blockId == null || blockId.isEmpty()) {
            return fallback;
        }
        int id = blockModelLookup.applyAsInt(blockId);
        return id > 0 ? id : fallback;
    }
}
