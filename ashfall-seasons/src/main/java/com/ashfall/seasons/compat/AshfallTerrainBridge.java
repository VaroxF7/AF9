package com.ashfall.seasons.compat;

import java.lang.reflect.Method;
import java.util.Optional;

import net.neoforged.fml.ModList;

import com.ashfall.seasons.api.ClimateModification;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.climate.AshfallSeasonService;
import com.ashfall.seasons.config.SeasonsConfig;

/**
 * Optional, zero-hard-dependency soft integration bridge with {@code ashfall_terrain}.
 *
 * <p>When {@code ashfall_terrain} is installed, queries {@code com.ashfall.terrain.api.TerrainQueryRegistry}
 * via reflection so {@code ashfall_seasons} can evaluate analytical seasonal snowlines and temperatures
 * across distant terrain columns without requiring {@code ashfall_terrain} at compile time or runtime.
 */
public final class AshfallTerrainBridge {

    private static volatile boolean resolved = false;
    private static volatile Object terrainApi;
    private static volatile Method sampleColumnMethod;
    private static volatile Method biomeIdMethod;
    private static volatile Method temperatureMethod;
    private static volatile Method surfaceYMethod;

    private AshfallTerrainBridge() {}

    public static boolean isAshfallTerrainAvailable() {
        if (!SeasonsConfig.enableAshfallTerrainSoftIntegration) {
            return false;
        }
        try {
            if (ModList.get() != null && !ModList.get().isLoaded("ashfall_terrain")) {
                return false;
            }
        } catch (Throwable ignored) {
            // Standalone / unit test environment without FML ModList
        }
        ensureResolved();
        return terrainApi != null && sampleColumnMethod != null;
    }

    /**
     * Evaluates seasonal climate at {@code (blockX, blockZ)} using {@code ashfall_terrain}'s analytical
     * terrain query if present, or returns {@link Optional#empty()} when running standalone.
     */
    public static Optional<ClimateModification> evaluateAnalyticalColumn(
            long seed, int blockX, int blockZ, int seaLevel, SeasonState state) {
        if (!isAshfallTerrainAvailable()) {
            return Optional.empty();
        }
        try {
            Object col = sampleColumnMethod.invoke(terrainApi, seed, blockX, blockZ, seaLevel);
            if (col == null) return Optional.empty();
            String biomeId = (String) biomeIdMethod.invoke(col);
            float temp = (Float) temperatureMethod.invoke(col);
            int surfaceY = (Integer) surfaceYMethod.invoke(col);
            return Optional.of(AshfallSeasonService.INSTANCE.evaluateClimate(biomeId, temp, surfaceY, state));
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    private static void ensureResolved() {
        if (resolved) return;
        synchronized (AshfallTerrainBridge.class) {
            if (resolved) return;
            try {
                Class<?> registryCls = Class.forName("com.ashfall.terrain.api.TerrainQueryRegistry");
                Method getMethod = registryCls.getMethod("get");
                Object api = getMethod.invoke(null);
                if (api != null) {
                    Method sampleCol = api.getClass().getMethod("sampleColumn", long.class, int.class, int.class, int.class);
                    Class<?> colCls = sampleCol.getReturnType();
                    terrainApi = api;
                    sampleColumnMethod = sampleCol;
                    biomeIdMethod = colCls.getMethod("biomeId");
                    temperatureMethod = colCls.getMethod("temperature");
                    surfaceYMethod = colCls.getMethod("surfaceY");
                }
            } catch (Throwable ignored) {
                terrainApi = null;
            } finally {
                resolved = true;
            }
        }
    }
}
