package com.ashfall.terrain.gpu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import com.ashfall.terrain.gpu.GpuCard.Maker;
import org.junit.jupiter.api.Test;

/** Which of several graphics cards a computer has does the terrain. */
class GpuCardTest {
    private static final GpuCard RADEON = new GpuCard("RX 9070 XT", Maker.AMD, 64, 2970, 16304, true, true);
    private static final GpuCard GEFORCE = new GpuCard("RTX 4070", Maker.NVIDIA, 46, 2475, 12281, true, true);
    private static final GpuCard INSIDE = new GpuCard("Radeon Graphics", Maker.AMD, 2, 2200, 32000, false, true);
    private static final GpuCard ARC = new GpuCard("Arc A770", Maker.INTEL, 512, 2400, 16000, true, false);

    private static GpuCard best(GpuCard... cards) {
        List<GpuCard> list = new ArrayList<>(List.of(cards));
        list.sort(null);
        return list.get(0);
    }

    @Test
    void theStrongestCardOfItsOwnComesFirst() {
        assertEquals(RADEON, best(INSIDE, RADEON));
        assertEquals(RADEON, best(GEFORCE, INSIDE, RADEON));
        assertEquals(GEFORCE, best(INSIDE, GEFORCE));
    }

    @Test
    void aCardWithoutDoublesIsTheLastChoice() {
        assertEquals(INSIDE, best(ARC, INSIDE));
    }

    @Test
    void makersAreFoundByNumberOrName() {
        assertEquals(Maker.AMD, Maker.of(0x1002, "Advanced Micro Devices, Inc."));
        assertEquals(Maker.AMD, Maker.of(0, "Advanced Micro Devices, Inc."));
        assertEquals(Maker.NVIDIA, Maker.of(0x10DE, "NVIDIA Corporation"));
        assertEquals(Maker.INTEL, Maker.of(0x8086, "Intel(R) Corporation"));
        assertEquals(Maker.OTHER, Maker.of(0, "The pocl project"));
    }
}
