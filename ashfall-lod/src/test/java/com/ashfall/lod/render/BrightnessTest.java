package com.ashfall.lod.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BrightnessTest {

    /** The game takes the average of four blocks: 1 for open ones, 0.2 for full ones. */
    @Test
    void cornersAreAsDarkAsInTheGame() {
        for (int blocks = 0; blocks < 8; blocks++) {
            int sideA = blocks & 1;
            int sideB = blocks >> 1 & 1;
            int diagonal = sideA + sideB == 2 ? 1 : blocks >> 2;
            float game = (1f + bright(sideA) + bright(sideB) + bright(diagonal)) / 4f;
            float lod = 1f - ColumnMesher.corner(0, sideA, sideB, blocks >> 2) * ColumnMesher.CORNER_DARKNESS;
            assertEquals(game, lod, 1.0E-5f, "blocks " + blocks);
        }
        assertEquals(3, ColumnMesher.corner(1, 1, 1, 1), "fits into two bits");
    }

    private static float bright(int full) {
        return full == 1 ? 0.2f : 1f;
    }

    @Test
    void smallerPicturesGiveTheSameLight() {
        int white = 0xFFFFFFFF;
        int black = 0xFF000000;
        int[] half = TileAtlas.half(new int[] {white, black, black, white}, 2, false);
        // Half of the light, which is brighter than the middle of the two numbers.
        assertEquals(188, half[0] & 255, 1);
        assertArrayEquals(new int[] {0xFF336699}, TileAtlas.half(new int[] {0xFF336699, 0xFF336699, 0xFF336699, 0xFF336699}, 2, false));
    }

    @Test
    void holesDoNotDarkenPlants() {
        assertEquals(0x80408020, TileAtlas.half(new int[] {0xFF408020, 0, 0, 0xFF408020}, 2, true)[0]);
    }
}
