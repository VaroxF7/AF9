package me.cortex.voxy.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The threads SeedGen takes on different processors. */
class HardwareProfileTest {
    private static HardwareProfile cpu(int cores, int small, int threads) {
        return new HardwareProfile("test", cores, small, threads, 8192);
    }

    @Test
    void leavesRoomForTheGame() {
        assertEquals(5, cpu(8, 0, 16).fillThreads());
        assertEquals(14, cpu(8, 0, 16).pregenThreads());
        assertEquals(9, cpu(8, 8, 24).fillThreads());
        assertEquals(1, cpu(2, 0, 2).fillThreads());
    }

    @Test
    void neverTakesNothingOrEverything() {
        for (int threads = 1; threads <= 128; threads++) {
            HardwareProfile cpu = cpu(Math.max(1, threads / 2), 0, threads);
            assertTrue(cpu.fillThreads() >= 1 && cpu.fillThreads() <= Math.max(1, threads - 1), threads + " threads");
            assertTrue(cpu.pregenThreads() >= 1 && cpu.pregenThreads() <= Math.max(1, threads - 1), threads + " threads");
        }
    }

    @Test
    void readsThisComputer() {
        HardwareProfile here = HardwareProfile.get();
        assertEquals(Runtime.getRuntime().availableProcessors(), here.threads());
        assertTrue(here.cores() >= 1);
    }
}
