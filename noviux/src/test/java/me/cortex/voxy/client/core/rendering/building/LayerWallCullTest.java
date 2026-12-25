package me.cortex.voxy.client.core.rendering.building;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The wall of a sand/snow layer is dropped behind an equal or taller layer and kept in front of a lower one. */
class LayerWallCullTest {
    private static final long MODEL_A = 5L << 26, MODEL_B = 9L << 26;

    /** metadata with face byte = exists (not 0xFF), bits 4-6 = layer count on the four side faces */
    private static long layerMeta(int layers) {
        long meta = 0;
        for (int face = 2; face < 6; face++) meta |= (long) (0b100 | (layers << 4)) << (8 * face);
        meta |= 0xFFFFL;//faces 0 and 1 (down and up): not needed here, mark as missing
        return meta;
    }

    @Test
    void wallBehindEqualOrTallerLayerIsCulled() {
        assertFalse(RenderDataFactory.shouldMeshNonOpaqueBlockFace(2, MODEL_A, layerMeta(3), MODEL_B, layerMeta(3)));
        assertFalse(RenderDataFactory.shouldMeshNonOpaqueBlockFace(5, MODEL_A, layerMeta(3), MODEL_B, layerMeta(7)));
    }

    @Test
    void wallInFrontOfLowerLayerStays() {
        assertTrue(RenderDataFactory.shouldMeshNonOpaqueBlockFace(2, MODEL_A, layerMeta(4), MODEL_B, layerMeta(3)));
        assertTrue(RenderDataFactory.shouldMeshNonOpaqueBlockFace(4, MODEL_A, layerMeta(1), MODEL_B, 0L | 0xFFFFFFFFFFFFL));
    }
}
