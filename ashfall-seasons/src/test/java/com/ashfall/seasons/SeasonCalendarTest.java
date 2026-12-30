package com.ashfall.seasons;

import org.junit.jupiter.api.Test;

import com.ashfall.seasons.api.Season;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.api.SubSeason;
import com.ashfall.seasons.calendar.SeasonCalendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeasonCalendarTest {

    @Test
    void calendarProgressesDeterministicallyThroughAll12SubSeasons() {
        int daysPerSub = 8;
        int daysPerYear = daysPerSub * 12;

        for (int day = 0; day < daysPerYear * 2; day++) {
            long ticks = day * SeasonCalendar.TICKS_PER_DAY + 6000L;
            SeasonState state = SeasonCalendar.evaluate(ticks, daysPerSub, SubSeason.EARLY_SPRING, 0L);
            int expectedSubIdx = (day % daysPerYear) / daysPerSub;
            int expectedDayInSub = (day % daysPerSub) + 1;

            assertEquals(SubSeason.byIndex(expectedSubIdx), state.subSeason(), "Day " + day);
            assertEquals(expectedDayInSub, state.dayOfSubSeason(), "Day " + day);
            assertTrue(state.yearProgress() >= 0.0f && state.yearProgress() < 1.0f);
        }
    }

    @Test
    void thermalPhasePeaksInMidSummerAndTroughsInMidWinter() {
        SeasonState midSummer = SeasonCalendar.evaluate(
                (4L * 8L + 4L) * SeasonCalendar.TICKS_PER_DAY, 8, SubSeason.EARLY_SPRING, 0L);
        SeasonState midWinter = SeasonCalendar.evaluate(
                (10L * 8L + 4L) * SeasonCalendar.TICKS_PER_DAY, 8, SubSeason.EARLY_SPRING, 0L);

        assertEquals(Season.SUMMER, midSummer.season());
        assertEquals(Season.WINTER, midWinter.season());
        assertTrue(midSummer.thermalPhase() > 0.85f, "Expected mid summer thermal phase > 0.85, got " + midSummer.thermalPhase());
        assertTrue(midWinter.thermalPhase() < -0.85f, "Expected mid winter thermal phase < -0.85, got " + midWinter.thermalPhase());
    }

    @Test
    void computeOffsetForSubSeasonLandsExactlyOnTargetDayOne() {
        long dayTime = 17L * SeasonCalendar.TICKS_PER_DAY + 3500L;
        for (SubSeason target : SubSeason.values()) {
            long offset = SeasonCalendar.computeOffsetForSubSeason(dayTime, 8, SubSeason.EARLY_SPRING, target);
            SeasonState state = SeasonCalendar.evaluate(dayTime, 8, SubSeason.EARLY_SPRING, offset);
            assertEquals(target, state.subSeason());
            assertEquals(1, state.dayOfSubSeason());
        }
    }
}
