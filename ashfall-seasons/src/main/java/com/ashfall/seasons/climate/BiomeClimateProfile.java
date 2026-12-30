package com.ashfall.seasons.climate;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.ashfall.seasons.api.ClimateModification;
import com.ashfall.seasons.api.Season;
import com.ashfall.seasons.api.SeasonState;

/**
 * Data-driven climate curve profile loaded from {@code data/<ns>/climate/*.json}.
 * Governs seasonal temperature delta, snowline altitude shift, crop growth multipliers, and foliage color tint.
 */
public record BiomeClimateProfile(
        String id,
        List<String> biomes,
        float winterTempDelta,
        float summerTempDelta,
        float winterSnowlineDrop,
        float summerSnowlineRise,
        float springCropMultiplier,
        float summerCropMultiplier,
        float autumnCropMultiplier,
        float winterCropMultiplier,
        int autumnFoliageRgb,
        int winterFoliageRgb
) {
    public static final Codec<BiomeClimateProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(BiomeClimateProfile::id),
            Codec.STRING.listOf().optionalFieldOf("biomes", List.of()).forGetter(BiomeClimateProfile::biomes),
            Codec.FLOAT.optionalFieldOf("winterTempDelta", -0.40f).forGetter(BiomeClimateProfile::winterTempDelta),
            Codec.FLOAT.optionalFieldOf("summerTempDelta", 0.20f).forGetter(BiomeClimateProfile::summerTempDelta),
            Codec.FLOAT.optionalFieldOf("winterSnowlineDrop", 40.0f).forGetter(BiomeClimateProfile::winterSnowlineDrop),
            Codec.FLOAT.optionalFieldOf("summerSnowlineRise", 20.0f).forGetter(BiomeClimateProfile::summerSnowlineRise),
            Codec.FLOAT.optionalFieldOf("springCropMultiplier", 1.10f).forGetter(BiomeClimateProfile::springCropMultiplier),
            Codec.FLOAT.optionalFieldOf("summerCropMultiplier", 1.20f).forGetter(BiomeClimateProfile::summerCropMultiplier),
            Codec.FLOAT.optionalFieldOf("autumnCropMultiplier", 0.90f).forGetter(BiomeClimateProfile::autumnCropMultiplier),
            Codec.FLOAT.optionalFieldOf("winterCropMultiplier", 0.30f).forGetter(BiomeClimateProfile::winterCropMultiplier),
            Codec.INT.optionalFieldOf("autumnFoliageRgb", 0xD47220).forGetter(BiomeClimateProfile::autumnFoliageRgb),
            Codec.INT.optionalFieldOf("winterFoliageRgb", 0x7B8B8A).forGetter(BiomeClimateProfile::winterFoliageRgb)
    ).apply(instance, BiomeClimateProfile::new));

    public static final BiomeClimateProfile DEFAULT_TEMPERATE = new BiomeClimateProfile(
            "ashfall_seasons:default_temperate",
            List.of(),
            -0.45f, 0.25f, 48.0f, 24.0f,
            1.15f, 1.25f, 0.90f, 0.25f,
            0xD47220, 0x7B8B8A);

    public static final BiomeClimateProfile DEFAULT_ALPINE = new BiomeClimateProfile(
            "ashfall_seasons:default_alpine",
            List.of("ashfall_terrain:emerald_mountains", "minecraft:jagged_peaks", "minecraft:stony_peaks", "minecraft:frozen_peaks"),
            -0.60f, 0.15f, 64.0f, 20.0f,
            0.85f, 1.00f, 0.65f, 0.10f,
            0xB09440, 0x99A9B6);

    public static final BiomeClimateProfile DEFAULT_ARID = new BiomeClimateProfile(
            "ashfall_seasons:default_arid",
            List.of("minecraft:desert", "minecraft:badlands", "minecraft:savanna"),
            -0.15f, 0.35f, 8.0f, 40.0f,
            1.00f, 0.75f, 1.00f, 0.95f,
            0xBD9F48, 0xA49650);

    public static final BiomeClimateProfile DEFAULT_TROPICAL = new BiomeClimateProfile(
            "ashfall_seasons:default_tropical",
            List.of("minecraft:jungle", "minecraft:sparse_jungle", "minecraft:mangrove_swamp"),
            -0.05f, 0.10f, 0.0f, 12.0f,
            1.20f, 1.20f, 1.15f, 1.10f,
            0x55A038, 0x4F9834);

    /**
     * Evaluates this profile for {@code (baseTemperature, elevationY, state)} with smooth seasonal interpolation.
     */
    public ClimateModification evaluate(float baseTemperature, int elevationY, SeasonState state) {
        float phase = state.thermalPhase(); // +1 Mid Summer .. -1 Mid Winter
        float tempOffset = phase >= 0.0f ? phase * summerTempDelta : (-phase) * winterTempDelta;
        float snowlineShift = phase >= 0.0f ? phase * summerSnowlineRise : phase * winterSnowlineDrop;
        float effectiveTemp = baseTemperature + tempOffset;

        float cropMult = switch (state.season()) {
            case SPRING -> springCropMultiplier;
            case SUMMER -> summerCropMultiplier;
            case AUTUMN -> autumnCropMultiplier;
            case WINTER -> winterCropMultiplier;
        };

        int foliageRgb = switch (state.season()) {
            case AUTUMN -> autumnFoliageRgb;
            case WINTER -> winterFoliageRgb;
            case SPRING -> 0x62B84A;
            case SUMMER -> 0x48A836;
        };

        // Baseline snowline ~128 in temperate biomes, adjusted by base temperature and seasonal snowline shift
        float baseSnowline = 128.0f + (baseTemperature * 60.0f);
        float effectiveSnowline = baseSnowline + snowlineShift;
        boolean shouldSnow = effectiveTemp <= 0.15f || elevationY >= effectiveSnowline;

        return new ClimateModification(
                id, tempOffset, effectiveTemp, snowlineShift, cropMult, foliageRgb, shouldSnow);
    }
}
