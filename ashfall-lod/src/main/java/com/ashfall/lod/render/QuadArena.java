package com.ashfall.lod.render;

import java.util.Map;
import java.util.TreeMap;

/**
 * Hands out ranges of one large buffer. Free neighbours are joined again.
 */
final class QuadArena {

    /** start → length */
    private final TreeMap<Integer, Integer> free = new TreeMap<>();
    private int capacity;
    private int used;

    QuadArena(int capacity) {
        this.capacity = capacity;
        free.put(0, capacity);
    }

    /** @return start of the range, or -1 when no free range is large enough */
    int allocate(int length) {
        Map.Entry<Integer, Integer> best = null;
        for (Map.Entry<Integer, Integer> range : free.entrySet()) {
            if (range.getValue() >= length && (best == null || range.getValue() < best.getValue())) {
                best = range;
                if (range.getValue() == length) {
                    break;
                }
            }
        }
        if (best == null) {
            return -1;
        }
        int start = best.getKey();
        int rest = best.getValue() - length;
        free.remove(start);
        if (rest > 0) {
            free.put(start + length, rest);
        }
        used += length;
        return start;
    }

    void release(int start, int length) {
        used -= length;
        Map.Entry<Integer, Integer> before = free.lowerEntry(start);
        if (before != null && before.getKey() + before.getValue() == start) {
            free.remove(before.getKey());
            start = before.getKey();
            length += before.getValue();
        }
        Integer after = free.remove(start + length);
        if (after != null) {
            length += after;
        }
        free.put(start, length);
    }

    void grow(int newCapacity) {
        int added = newCapacity - capacity;
        int start = capacity;
        capacity = newCapacity;
        used += added;
        release(start, added);
    }

    int capacity() {
        return capacity;
    }

    int used() {
        return used;
    }
}
