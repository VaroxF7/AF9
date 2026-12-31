package com.ashfall.lod.world;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LodSectionTest {

    /** One value stays a constant, up to 256 need a byte per voxel, more need two. */
    @Test
    void survivesStorageAtEveryPaletteSize() throws IOException {
        for (int kinds : new int[] {1, 2, 256, 257, 5000}) {
            Random random = new Random(kinds);
            LodSection section = new LodSection(42);
            long[] expected = new long[LodSection.VOLUME];
            for (int round = 0; round < 2; round++) {
                for (int i = 0; i < expected.length; i++) {
                    expected[i] = LodVoxel.lit(1 + random.nextInt(kinds), i & 7, random.nextInt(2), 15);
                    section.set(i, expected[i]);
                }
            }
            LodSection loaded = LodSection.decode(42, section.encode());
            long[] actual = new long[LodSection.VOLUME];
            section.copyTo(actual);
            assertArrayEquals(expected, actual);
            loaded.copyTo(actual);
            assertArrayEquals(expected, actual);
            assertTrue(loaded.hasBlocks());
        }
    }

    @Test
    void knowsWhenTheLastBlockIsGone() throws IOException {
        LodSection section = new LodSection(1);
        assertFalse(section.set(7, LodVoxel.OPEN_AIR));
        assertTrue(section.set(7, LodVoxel.opaque(3, 0)));
        assertFalse(section.set(7, LodVoxel.opaque(3, 0)));
        assertTrue(section.hasBlocks());
        section.set(7, LodVoxel.air(4, 9));
        assertFalse(section.hasBlocks());
        assertEquals(LodVoxel.air(4, 9), LodSection.decode(1, section.encode()).get(7));
    }

    @Test
    void refusesDamagedData() {
        LodSection section = new LodSection(1);
        section.set(0, LodVoxel.opaque(3, 0));
        byte[] data = section.encode();
        data[1] ^= 0x55;
        assertThrows(IOException.class, () -> LodSection.decode(1, data));
        assertThrows(IOException.class, () -> LodSection.decode(1, new byte[3]));
    }
}
