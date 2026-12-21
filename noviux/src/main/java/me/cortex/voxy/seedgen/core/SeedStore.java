package me.cortex.voxy.seedgen.core;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongFunction;
import java.util.function.ToIntFunction;

/**
 * Chunks of one stage of the pipeline, by chunk position. Each is made once by the first thread that needs it, others that need it meanwhile wait for it. Everything
 * in here follows from the seed alone, so an entry can be dropped at any time and made again; the ones not asked for the longest go when the store is full.
 */
final class SeedStore<T> {
    private static final class Slot<T> extends ReentrantLock {
        volatile T value;
        volatile long used;
        int weight;
    }

    private final ConcurrentHashMap<Long, Slot<T>> slots = new ConcurrentHashMap<>();
    private final LongFunction<T> maker;
    private final ToIntFunction<T> weigher;
    private final AtomicLong weight = new AtomicLong();
    private final AtomicLong clock = new AtomicLong();
    private final AtomicBoolean trimming = new AtomicBoolean();
    private final AtomicLong made = new AtomicLong();
    private volatile long capacity;

    SeedStore(long capacity, ToIntFunction<T> weigher, LongFunction<T> maker) {
        this.capacity = capacity;
        this.weigher = weigher;
        this.maker = maker;
    }

    T get(long key) {
        Slot<T> slot = this.slots.computeIfAbsent(key, k -> new Slot<>());
        T value = slot.value;
        if (value == null) {
            slot.lock();
            value = this.fill(key, slot);
        }
        slot.used = this.clock.incrementAndGet();
        return value;
    }

    /** makes the entry unless it is there, or another thread is at it: then it returns false at once, and the caller can do something else first */
    boolean prepare(long key) {
        Slot<T> slot = this.slots.computeIfAbsent(key, k -> new Slot<>());
        if (slot.value == null) {
            if (!slot.tryLock()) return false;
            this.fill(key, slot);
        }
        slot.used = this.clock.incrementAndGet();
        return true;
    }

    /** the caller holds the slot, which is let go here */
    private T fill(long key, Slot<T> slot) {
        T value;
        try {
            value = slot.value;
            if (value == null) {
                value = this.maker.apply(key);
                slot.weight = this.weigher.applyAsInt(value);
                slot.used = this.clock.incrementAndGet();
                slot.value = value;
                this.made.incrementAndGet();
                // the slot may have been dropped while this thread waited to fill it: then it is not counted and only this caller sees the value
                if (this.slots.get(key) == slot) this.weight.addAndGet(slot.weight);
            }
        } finally {
            slot.unlock();
        }
        if (this.weight.get() > this.capacity) this.trim();
        return value;
    }

    boolean holds(long key) {
        Slot<T> slot = this.slots.get(key);
        return slot != null && slot.value != null;
    }

    long made() {
        return this.made.get();
    }

    int size() {
        return this.slots.size();
    }

    long weight() {
        return this.weight.get();
    }

    void clear() {
        this.slots.clear();
        this.weight.set(0L);
    }

    /** drops the least recently used quarter */
    private void trim() {
        if (!this.trimming.compareAndSet(false, true)) return;
        try {
            long[] ages = new long[this.slots.size() + 64];
            int count = 0;
            for (Slot<T> slot : this.slots.values()) {
                if (slot.value != null && count < ages.length) ages[count++] = slot.used;
            }
            if (count == 0) return;
            Arrays.sort(ages, 0, count);
            long limit = ages[count / 4];
            this.slots.entrySet().removeIf(entry -> {
                Slot<T> slot = entry.getValue();
                if (slot.value == null || slot.used > limit) return false;
                this.weight.addAndGet(-slot.weight);
                return true;
            });
        } finally {
            this.trimming.set(false);
        }
    }
}
