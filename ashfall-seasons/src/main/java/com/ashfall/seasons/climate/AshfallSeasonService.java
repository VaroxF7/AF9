package com.ashfall.seasons.climate;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import com.ashfall.seasons.api.ClimateModification;
import com.ashfall.seasons.api.ISeasonApi;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.api.SubSeason;
import com.ashfall.seasons.calendar.SeasonCalendar;
import com.ashfall.seasons.config.SeasonsConfig;

/**
 * Thread-safe default implementation of {@link ISeasonApi}.
 */
public final class AshfallSeasonService implements ISeasonApi {

    public static final AshfallSeasonService INSTANCE = new AshfallSeasonService();

    private final ClimateProfileManager profileManager = new ClimateProfileManager();
    private final AtomicReference<SeasonState> currentState = new AtomicReference<>(SeasonState.DEFAULT);
    private final AtomicLong manualDayOffset = new AtomicLong(0L);

    private AshfallSeasonService() {}

    public ClimateProfileManager profileManager() {
        return profileManager;
    }

    public long getDayOffset() {
        return manualDayOffset.get();
    }

    public void setDayOffset(long offset) {
        manualDayOffset.set(offset);
    }

    public void addDays(long days) {
        manualDayOffset.addAndGet(days);
    }

    public void updateCurrentState(SeasonState state) {
        if (state != null) {
            currentState.set(state);
        }
    }

    @Override
    public SeasonState computeState(long dayTime) {
        int daysPerSub = SeasonsConfig.daysPerSubSeason;
        SubSeason start = SubSeason.byId(SeasonsConfig.startSubSeason);
        return SeasonCalendar.evaluate(dayTime, daysPerSub, start, manualDayOffset.get());
    }

    @Override
    public SeasonState getCurrentState() {
        return currentState.get();
    }

    @Override
    public ClimateModification evaluateClimate(String biomeId, float baseTemperature, int elevationY, SeasonState state) {
        BiomeClimateProfile profile = profileManager.resolveForBiome(biomeId);
        return profile.evaluate(baseTemperature, elevationY, state != null ? state : getCurrentState());
    }
}
