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

    @Test
    void facesWithATintedPartKeepTheirAverage() {
        // One half is plain, the other takes the biome colour.
        TileAtlas.Mix mix = TileAtlas.Mix.of(new int[] {0x00808080, 0xFFFFFFFF});
        assertEquals(0xFF5C5CCD, mix.color(0xFF0000FF), "red tint");
    }

    @Test
    void farFacesKeepTheirAverageDarkness() {
        // One, two, three and no blocks at (low a, low b), (high a, low b), (low a, high b), (high a, high b).
        long corners = 1 | 2 << 2 | 3 << 4;
        long[] upright = {corners << 40 | 77, 0};
        ColumnMesher.levelCorners(upright, false);
        assertEquals(6, upright[0] >> 40 & 15, "one and a half blocks at the bottom");
        assertEquals(6, upright[0] >> 44, "and at the top");
        assertEquals(77, upright[0] & 0xFFFF);
        long[] flat = {(corners | 3 << 6) << 40};
        ColumnMesher.levelCorners(flat, true);
        assertEquals(9 | 9 << 4, flat[0] >> 40, "two and a quarter blocks everywhere");
    }
}
