package com.ashfall.seasons.api;

/**
 * Public, standalone API exposed by {@code ashfall_seasons} for querying calendar state and
 * data-driven biome seasonal climate curves. Zero hard coupling to any worldgen mod.
 */
public interface ISeasonApi {

    String MOD_ID = "ashfall_seasons";
    String VERSION = "26.4.1-1.0.0";

    /** Computes deterministic {@link SeasonState} from raw world {@code dayTime}. */
    SeasonState computeState(long dayTime);

    /** Returns the most recently synced/active {@link SeasonState} on this side. */
    SeasonState getCurrentState();

    /** Evaluates seasonal climate modifiers for a biome at {@code elevationY}. */
    ClimateModification evaluateClimate(String biomeId, float baseTemperature, int elevationY, SeasonState state);
}
