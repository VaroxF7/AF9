package com.ashfall.seasons.climate;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry of active {@link BiomeClimateProfile}s keyed by biome resource ID.
 * Loaded from datapacks ({@code data/ashfall_seasons/climate/*.json}) with built-in sensible fallbacks.
 */
public final class ClimateProfileManager {

    private final ConcurrentHashMap<String, BiomeClimateProfile> byBiomeId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, BiomeClimateProfile> byProfileId = new ConcurrentHashMap<>();

    public ClimateProfileManager() {
        registerDefaults();
    }

    public void registerDefaults() {
        registerProfile(BiomeClimateProfile.DEFAULT_TEMPERATE);
        registerProfile(BiomeClimateProfile.DEFAULT_ALPINE);
        registerProfile(BiomeClimateProfile.DEFAULT_ARID);
        registerProfile(BiomeClimateProfile.DEFAULT_TROPICAL);
    }

    public void replaceAll(Collection<BiomeClimateProfile> profiles) {
        byBiomeId.clear();
        byProfileId.clear();
        registerDefaults();
        for (BiomeClimateProfile profile : profiles) {
            registerProfile(profile);
        }
    }

    public void registerProfile(BiomeClimateProfile profile) {
        byProfileId.put(profile.id(), profile);
        for (String biomeId : profile.biomes()) {
            byBiomeId.put(biomeId, profile);
        }
    }

    public BiomeClimateProfile resolveForBiome(String biomeId) {
        if (biomeId != null) {
            BiomeClimateProfile exact = byBiomeId.get(biomeId);
            if (exact != null) return exact;
            if (biomeId.contains("jungle") || biomeId.contains("mangrove")) return BiomeClimateProfile.DEFAULT_TROPICAL;
            if (biomeId.contains("desert") || biomeId.contains("badlands") || biomeId.contains("savanna")) return BiomeClimateProfile.DEFAULT_ARID;
            if (biomeId.contains("peak") || biomeId.contains("mountain") || biomeId.contains("alpine")) return BiomeClimateProfile.DEFAULT_ALPINE;
        }
        return BiomeClimateProfile.DEFAULT_TEMPERATE;
    }

    public Map<String, BiomeClimateProfile> allProfiles() {
        return Map.copyOf(byProfileId);
    }
}
