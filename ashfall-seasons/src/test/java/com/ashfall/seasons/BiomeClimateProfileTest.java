package com.ashfall.seasons;

import org.junit.jupiter.api.Test;

import com.ashfall.seasons.api.ClimateModification;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.api.SubSeason;
import com.ashfall.seasons.calendar.SeasonCalendar;
import com.ashfall.seasons.climate.AshfallSeasonService;
import com.ashfall.seasons.climate.BiomeClimateProfile;
import com.ashfall.seasons.compat.AshfallTerrainBridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomeClimateProfileTest {

    @Test
    void temperateWinterIsColderAndDropsSnowlineComparedToSummer() {
        SeasonState summer = SeasonCalendar.evaluate(36L * SeasonCalendar.TICKS_PER_DAY, 8, SubSeason.EARLY_SPRING, 0L);
        SeasonState winter = SeasonCalendar.evaluate(84L * SeasonCalendar.TICKS_PER_DAY, 8, SubSeason.EARLY_SPRING, 0L);

        ClimateModification sumMod = AshfallSeasonService.INSTANCE.evaluateClimate("minecraft:plains", 0.5f, 110, summer);
        ClimateModification winMod = AshfallSeasonService.INSTANCE.evaluateClimate("minecraft:plains", 0.5f, 110, winter);

        assertTrue(winMod.effectiveTemperature() < sumMod.effectiveTemperature());
        assertTrue(winMod.snowfallAltitudeOffset() < sumMod.snowfallAltitudeOffset());
        assertTrue(sumMod.cropGrowthMultiplier() > winMod.cropGrowthMultiplier());
        assertTrue(winMod.shouldSnowAtElevation());
        assertFalse(sumMod.shouldSnowAtElevation());
    }

    @Test
    void tropicalProfileStaysMildAcrossSeasons() {
        SeasonState winter = SeasonCalendar.evaluate(84L * SeasonCalendar.TICKS_PER_DAY, 8, SubSeason.EARLY_SPRING, 0L);
        ClimateModification tropWin = AshfallSeasonService.INSTANCE.evaluateClimate("minecraft:jungle", 0.95f, 70, winter);
        assertEquals(BiomeClimateProfile.DEFAULT_TROPICAL.id(), tropWin.profileId());
        assertFalse(tropWin.shouldSnowAtElevation());
        assertTrue(tropWin.cropGrowthMultiplier() >= 1.0f);
    }

    @Test
    void standaloneSeasonsHandlesMissingAshfallTerrainGracefully() {
        SeasonState state = SeasonState.DEFAULT;
        // Without ashfall_terrain on classpath, soft bridge must return empty without throwing
        assertTrue(AshfallTerrainBridge.evaluateAnalyticalColumn(42L, 0, 0, 63, state).isEmpty());
    }
}
