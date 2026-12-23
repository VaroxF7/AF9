package me.cortex.voxy.client.core.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelAtlasTest {
    @Test
    void growsByDoublingUntilTheModelFits() {
        assertEquals(32, ModelStore.rowsFor(0, 32));
        assertEquals(32, ModelStore.rowsFor(32 * 256 - 1, 32));
        assertEquals(64, ModelStore.rowsFor(32 * 256, 32));
        assertEquals(128, ModelStore.rowsFor(100 * 256, 32));
        assertEquals(256, ModelStore.rowsFor(0xFFFF, 32));//the last possible model still fits into the largest atlas
        assertEquals(256, ModelStore.rowsFor(0xFFFF, 256));
    }

    @Test
    void noModelIsEverOutsideItsAtlas() {
        int rows = ModelStore.INITIAL_ATLAS_ROWS;
        for (int id = 0; id <= 0xFFFF; id++) {
            rows = ModelStore.rowsFor(id, rows);
            assertTrue((id >> 8) < rows, "model " + id);
        }
    }
}
