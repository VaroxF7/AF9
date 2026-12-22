package me.cortex.voxy.seedgen.voxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** What a fill remembers of the tiles it stored, over a restart of the game too. */
class WrittenTilesTest {
    private static WrittenTiles saved(WrittenTiles tiles) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        tiles.write(new DataOutputStream(bytes));
        return WrittenTiles.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    @Test
    void keepsTheFinestLevelOnBothSidesOfZero() throws IOException {
        WrittenTiles tiles = new WrittenTiles();
        int[][] places = {{0, 0}, {-1, -1}, {31, 32}, {-32, 5}, {-33, -64}, {100000, -100000}};
        for (int i = 0; i < places.length; i++) {
            tiles.wrote(places[i][0], places[i][1], 3);
            tiles.wrote(places[i][0], places[i][1], i % 4);
            tiles.wrote(places[i][0], places[i][1], 4); // coarser than what is there
        }
        for (WrittenTiles each : new WrittenTiles[] {tiles, saved(tiles)}) {
            for (int i = 0; i < places.length; i++) assertEquals(Math.min(3, i % 4), each.levelOf(places[i][0], places[i][1], 9));
            assertEquals(9, each.levelOf(1, 0, 9));
            assertFalse(each.holds(0, -1));
        }
    }

    @Test
    void knowsAFullPatch() throws IOException {
        WrittenTiles tiles = new WrittenTiles();
        for (int z = -32; z < 0; z++) for (int x = 0; x < 32; x++) {
            assertFalse(tiles.patchFull(5, -5));
            tiles.wrote(x, z, 2);
        }
        assertTrue(tiles.patchFull(5, -5));
        assertTrue(saved(tiles).patchFull(31, -32));
        assertFalse(tiles.patchFull(5, 0));
    }

    @Test
    void namesTilesThatAreStored() {
        WrittenTiles tiles = new WrittenTiles();
        for (int z = -32; z < 0; z++) for (int x = -64; x < -32; x++) tiles.wrote(x, z, 1);
        int[] count = {0};
        tiles.some(20, (x, z, level) -> {
            assertEquals(level, tiles.levelOf(x, z, 9));
            count[0]++;
        });
        assertEquals(20, count[0]);
    }

    @Test
    void aBrokenFileIsRefused() {
        byte[] broken = new byte[4 + 8 + 1024];
        broken[3] = 1;
        broken[20] = 99;
        assertThrows(IOException.class, () -> WrittenTiles.read(new DataInputStream(new ByteArrayInputStream(broken))));
    }
}
