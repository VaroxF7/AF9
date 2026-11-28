package me.cortex.voxy.common.world.service;

import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkLightTest {
    private interface StarLightLightingProvider {}
    private static class StarlightEngine implements StarLightLightingProvider {}
    private static final class ThreadedStarlightEngine extends StarlightEngine {}

    @Test
    void starlightIsToldByItsInterfaceAlsoOnSubclasses() {
        assertTrue(ChunkLight.isStarlight(new StarlightEngine()));
        assertTrue(ChunkLight.isStarlight(new ThreadedStarlightEngine()));
        assertFalse(ChunkLight.isStarlight(new Object()));
    }

    @Test
    void openSkyAboveTheDataIsFullyLit() {
        var data = new DataLayer();
        data.set(3, 4, 5, 7);
        var layers = new DataLayer[]{data, null, null};
        ChunkLight.fillFromAbove(layers);
        assertSame(data, layers[0]);
        for (int i = 1; i < 3; i++) {
            assertEquals(15, layers[i].get(0, 0, 0));
            assertEquals(15, layers[i].get(15, 15, 15));
        }
    }

    @Test
    void gapsTakeTheBottomPlaneOfTheLayerAbove() {
        var above = new DataLayer();
        above.set(3, 0, 5, 9);
        above.set(3, 1, 5, 2);
        above.set(15, 0, 15, 4);
        var layers = new DataLayer[]{null, null, above};
        ChunkLight.fillFromAbove(layers);
        for (int i = 0; i < 2; i++) {
            for (int y = 0; y < 16; y++) {
                assertEquals(9, layers[i].get(3, y, 5));
                assertEquals(4, layers[i].get(15, y, 15));
                assertEquals(0, layers[i].get(0, y, 0));
            }
        }
    }

    @Test
    void gapsBelowAnAllDarkLayerStayDark() {
        var layers = new DataLayer[]{null, new DataLayer()};
        ChunkLight.fillFromAbove(layers);
        assertEquals(0, layers[0].get(8, 8, 8));
    }
}
