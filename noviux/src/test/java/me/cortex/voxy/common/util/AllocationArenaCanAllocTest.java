package me.cortex.voxy.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AllocationArenaCanAllocTest {

    @Test
    void tracksContiguousAndReclaimedFreeSpace() {
        AllocationArena arena = new AllocationArena();
        arena.setLimit(100);

        assertTrue(arena.canAlloc(60));
        long a = arena.alloc(60);
        assertEquals(0, a);

        assertTrue(arena.canAlloc(40));
        assertFalse(arena.canAlloc(41));

        long b = arena.alloc(40);
        assertEquals(60, b);
        assertFalse(arena.canAlloc(1));

        arena.free(a);
        assertTrue(arena.canAlloc(60));
        assertFalse(arena.canAlloc(61));

        long c = arena.alloc(60);
        assertEquals(0, c);
        assertFalse(arena.canAlloc(1));
    }
}
