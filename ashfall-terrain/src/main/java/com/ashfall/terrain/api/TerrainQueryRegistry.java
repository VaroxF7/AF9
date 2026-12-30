package com.ashfall.terrain.api;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lock-free global registry for discovering the active {@link ITerrainQueryApi} implementation.
 * Both {@code ashfall_lod} and {@code ashfall_seasons} can query this registry without hard
 * coupling to internal worldgen classes.
 */
public final class TerrainQueryRegistry {

    private static final AtomicReference<ITerrainQueryApi> ACTIVE = new AtomicReference<>(AshfallTerrainQueryService.INSTANCE);

    private TerrainQueryRegistry() {}

    public static void register(ITerrainQueryApi api) {
        ACTIVE.set(Objects.requireNonNull(api, "api"));
    }

    public static ITerrainQueryApi get() {
        return ACTIVE.get();
    }

    public static boolean isAvailable() {
        return ACTIVE.get() != null;
    }
}
