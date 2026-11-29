package me.cortex.voxy.common.world.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReceivedChunksTest {
    @Test
    void onlyChunksThatArrivedAreInTheTileMask() {
        var received = new ReceivedChunks();
        received.add(-8, -8);
        received.add(-1, -1);
        received.add(0, 0); // belongs to the next tile

        assertEquals(1L | 1L << 63, received.tileMask(-8, -8));
        assertEquals(1L, received.tileMask(0, 0));
    }

    @Test
    void unloadedAndClearedChunksAreBuiltAgain() {
        var received = new ReceivedChunks();
        received.add(3, 2);
        received.add(4, 2);
        received.remove(3, 2);
        assertEquals(1L << (2 * 8 + 4), received.tileMask(0, 0));
        received.clear();
        assertEquals(0L, received.tileMask(0, 0));
    }

    /** negative coordinates must not collide with their neighbours when packed */
    @Test
    void negativeCoordinatesStayApart() {
        var received = new ReceivedChunks();
        received.add(-1, 0);
        assertEquals(0L, received.tileMask(0, -8));
        assertEquals(1L << 7, received.tileMask(-8, 0));
    }
}
