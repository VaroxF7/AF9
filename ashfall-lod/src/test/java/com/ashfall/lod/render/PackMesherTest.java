package com.ashfall.lod.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackMesherTest {

    /** Pixels of the atlas for shader packs. */
    private static final int WIDTH = TileAtlas.PER_ROW * BakedBlock.TILE;
    private static final int HEIGHT = TileAtlas.PACK_TILES / TileAtlas.PER_ROW * BakedBlock.TILE;

    @Test
    void picturesNeverReachTheirNeighbours() {
        for (int tile : new int[] {0, 1, 127, 128, 9999, TileAtlas.PACK_TILES - 1}) {
            for (int corner = 0; corner < 4; corner++) {
                int place = TileAtlas.packPlace(tile, corner & 1, corner >> 1);
                double u = (place & 0xFFFF) / 65535.0 * WIDTH;
                double v = (place >>> 16) / 65535.0 * HEIGHT;
                assertEquals(tile % TileAtlas.PER_ROW, (int) (u / BakedBlock.TILE), "column of tile " + tile);
                assertEquals(tile / TileAtlas.PER_ROW, (int) (v / BakedBlock.TILE), "row of tile " + tile);
                assertEquals((corner & 1) * 15, (int) u % BakedBlock.TILE);
                assertEquals((corner >> 1) * 15, (int) v % BakedBlock.TILE);
            }
        }
    }

    @Test
    void verticesStayCloseToTheirAnchor() {
        for (int block = -30_000_000; block < 30_000_000; block += 511) {
            assertTrue(Math.abs(block - PackMesher.anchor(block)) <= 4096);
        }
        // An area of the coarsest level never spans two anchors.
        assertEquals(PackMesher.anchor(8192 - 512), PackMesher.anchor(8191));
    }

    @Test
    void cellsAreUnique() {
        assertEquals(31 | 30 << 5 | 29 << 10, PackMesher.cell(31, 29, 30));
    }
}
