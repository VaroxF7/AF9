package me.cortex.voxy.client.core.rendering.section.geometry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GeometryRoundingTest {
    @Test
    void sectionsAreRoundedUpToBlocksOf128Quads() {
        assertEquals(0, BasicAsyncGeometryManager.roundUpSize(0));
        assertEquals(128, BasicAsyncGeometryManager.roundUpSize(1));
        assertEquals(128, BasicAsyncGeometryManager.roundUpSize(128));
        assertEquals(256, BasicAsyncGeometryManager.roundUpSize(129));
        assertEquals(1152, BasicAsyncGeometryManager.roundUpSize(1025));
    }
}
