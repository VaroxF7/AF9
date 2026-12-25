package me.cortex.voxy.common.world;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SectionPackTest {
    private static void roundTrip(int values) {
        Random r = new Random(values);
        long[] palette = new long[values];
        for (int i = 0; i < values; i++) palette[i] = i == 0 ? 0 : r.nextLong();
        long[] data = new long[32 * 32 * 32];
        for (int i = 0; i < data.length; i++) data[i] = palette[i < values ? i : r.nextInt(values)];
        SectionPack pack = SectionPack.pack(data);
        assertNotNull(pack);
        long[] out = new long[data.length];
        java.util.Arrays.fill(out, -1);
        pack.unpack(out);
        assertArrayEquals(data, out);
    }

    @Test
    void keepsEveryVoxel() {
        for (int values : new int[]{1, 2, 255, 256, 257, 4096}) roundTrip(values);
    }

    @Test
    void leavesVeryMixedSectionsAlone() {
        long[] data = new long[32 * 32 * 32];
        for (int i = 0; i < data.length; i++) data[i] = i;
        assertNull(SectionPack.pack(data));
    }
}
