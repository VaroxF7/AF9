package com.ashfall.lod.render;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuadArenaTest {

    @Test
    void neverHandsOutTheSamePlaceTwice() {
        Random random = new Random(5);
        QuadArena arena = new QuadArena(1000);
        BitSet taken = new BitSet();
        List<int[]> ranges = new ArrayList<>();
        for (int i = 0; i < 20000; i++) {
            if (!ranges.isEmpty() && random.nextInt(100) < 48) {
                int[] range = ranges.remove(random.nextInt(ranges.size()));
                arena.release(range[0], range[1]);
                taken.clear(range[0], range[0] + range[1]);
            } else {
                int length = 1 + random.nextInt(60);
                int start = arena.allocate(length);
                if (start < 0) {
                    if (arena.capacity() < 4000) {
                        arena.grow(arena.capacity() + 500);
                    }
                    continue;
                }
                assertTrue(start + length <= arena.capacity());
                int next = taken.nextSetBit(start);
                assertTrue(next < 0 || next >= start + length);
                taken.set(start, start + length);
                ranges.add(new int[] {start, length});
            }
            assertEquals(taken.cardinality(), arena.used());
        }
        for (int[] range : ranges) {
            arena.release(range[0], range[1]);
        }
        assertEquals(0, arena.used());
        assertEquals(0, arena.allocate(arena.capacity()), "all free ranges must have been joined again");
    }
}
