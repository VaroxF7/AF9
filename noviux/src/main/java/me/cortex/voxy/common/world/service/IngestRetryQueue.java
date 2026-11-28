package me.cortex.voxy.common.world.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Chunks waiting to be recorded as LODs, one per position (the newest wins). An entry stays until it was recorded or its owner removes it (the
 * chunk was unloaded): one that cannot be recorded yet, because its light has not arrived or the LOD store is not up, is tried again with growing
 * pauses and is never given up on. Single threaded.
 */
public final class IngestRetryQueue<T> {
    private static final class Entry<T> {
        final T value;
        final long since;
        long dueAt;
        int tries;

        Entry(T value, long tick) {
            this.value = value;
            this.since = tick;
            this.dueAt = tick;
        }
    }

    private final LinkedHashMap<Long, Entry<T>> entries = new LinkedHashMap<>();

    public void add(long key, T value, long tick) {
        this.entries.remove(key);
        this.entries.put(key, new Entry<>(value, tick));
    }

    /** the waiting value for this position, null when there was none */
    public T remove(long key) {
        var entry = this.entries.remove(key);
        return entry == null ? null : entry.value;
    }

    public void clear() {
        this.entries.clear();
    }

    public int size() {
        return this.entries.size();
    }

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    /** how many entries have been waiting for more than this many ticks */
    public int waitingLongerThan(long tick, long age) {
        int count = 0;
        for (var entry : this.entries.values()) {
            if (tick - entry.since > age) count++;
        }
        return count;
    }

    /** ticks until the next try after this many failed ones: right away at first (light normally follows within a few ticks), then rarely */
    static int pauseAfter(int tries) {
        return tries < 40 ? 1 : (tries < 100 ? 5 : 20);
    }

    /**
     * Tries up to {@code budget} entries that are due, oldest first. {@code record} returns false when the entry cannot be recorded yet: it goes to
     * the back of the queue. Returns how many were recorded.
     */
    public int run(long tick, int budget, Predicate<T> record) {
        var due = new ArrayList<Map.Entry<Long, Entry<T>>>(budget);
        for (var pair : this.entries.entrySet()) {
            if (due.size() >= budget) break;
            if (pair.getValue().dueAt <= tick) due.add(Map.entry(pair.getKey(), pair.getValue()));
        }
        int recorded = 0;
        for (var pair : due) {
            var entry = pair.getValue();
            this.entries.remove(pair.getKey());
            if (record.test(entry.value)) {
                recorded++;
            } else {
                entry.dueAt = tick + pauseAfter(++entry.tries);
                this.entries.put(pair.getKey(), entry);
            }
        }
        return recorded;
    }
}
