package com.ashfall.seasons.calendar;

import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.api.SubSeason;

/**
 * Pure deterministic seasonal calendar math mapping Minecraft world time to {@link SeasonState}.
 */
public final class SeasonCalendar {

    public static final long TICKS_PER_DAY = 24000L;
    public static final int SUB_SEASONS_PER_YEAR = 12;

    private SeasonCalendar() {}

    /**
     * Computes {@link SeasonState} from total {@code dayTime} ticks, configurable {@code daysPerSubSeason},
     * starting {@link SubSeason}, and an optional manual {@code dayOffset}.
     */
    public static SeasonState evaluate(long dayTime, int daysPerSubSeason, SubSeason startSubSeason, long dayOffset) {
        int clampedDays = Math.max(1, daysPerSubSeason);
        long rawDay = Math.floorDiv(Math.max(0L, dayTime), TICKS_PER_DAY);
        long effectiveDay = Math.max(0L, rawDay + dayOffset + (long) startSubSeason.ordinal() * clampedDays);
        long daysPerYear = (long) clampedDays * SUB_SEASONS_PER_YEAR;
        long dayInYear = Math.floorMod(effectiveDay, daysPerYear);

        int subIndex = (int) (dayInYear / clampedDays);
        int dayOfSub = (int) (dayInYear % clampedDays) + 1;
        SubSeason subSeason = SubSeason.byIndex(subIndex);

        long tickInDay = Math.floorMod(Math.max(0L, dayTime), TICKS_PER_DAY);
        float exactDayInYear = dayInYear + (tickInDay / (float) TICKS_PER_DAY);
        float yearProgress = Math.max(0.0f, Math.min(0.99999f, exactDayInYear / (float) daysPerYear));

        return new SeasonState(
                subSeason.season(),
                subSeason,
                dayOfSub,
                clampedDays,
                yearProgress,
                rawDay);
    }

    /**
     * Computes the {@code dayOffset} needed so that {@code dayTime} lands on day 1 of {@code targetSubSeason}.
     */
    public static long computeOffsetForSubSeason(long dayTime, int daysPerSubSeason, SubSeason startSubSeason, SubSeason targetSubSeason) {
        int clampedDays = Math.max(1, daysPerSubSeason);
        long rawDay = Math.floorDiv(Math.max(0L, dayTime), TICKS_PER_DAY);
        long targetDayInYear = (long) targetSubSeason.ordinal() * clampedDays;
        long baseDay = rawDay + (long) startSubSeason.ordinal() * clampedDays;
        long daysPerYear = (long) clampedDays * SUB_SEASONS_PER_YEAR;
        long currentInYear = Math.floorMod(baseDay, daysPerYear);
        long delta = targetDayInYear - currentInYear;
        if (delta < 0) delta += daysPerYear;
        return delta;
    }
}
