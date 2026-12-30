package com.ashfall.seasons.api;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import com.ashfall.seasons.climate.AshfallSeasonService;

/**
 * Lock-free global registry allowing any mod (e.g. {@code ashfall_terrain}, {@code ashfall_lod}, farming mods)
 * to discover {@link ISeasonApi} softly without hard compile dependencies.
 */
public final class SeasonApiRegistry {

    private static final AtomicReference<ISeasonApi> ACTIVE = new AtomicReference<>(AshfallSeasonService.INSTANCE);

    private SeasonApiRegistry() {}

    public static void register(ISeasonApi api) {
        ACTIVE.set(Objects.requireNonNull(api, "api"));
    }

    public static ISeasonApi get() {
        return ACTIVE.get();
    }

    public static boolean isAvailable() {
        return ACTIVE.get() != null;
    }
}
