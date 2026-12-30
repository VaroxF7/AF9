package com.ashfall.quests.engine;

import java.util.BitSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Zero-idle-overhead dirty-slot throttled inventory tracker.
 *
 * <p>Instead of scanning every player's full inventory every server tick, listeners mark only
 * mutated inventory slots (or flag a player dirty on pickup/craft/container-close). The tracker
 * flushes dirty players at most once every {@code throttleIntervalTicks} ticks and skips idle
 * players completely (O(dirty players), 0 work when idle).
 */
public final class DirtySlotInventoryTracker {

    public static final int DEFAULT_THROTTLE_TICKS = 5;

    private final int throttleIntervalTicks;
    private final Map<UUID, PlayerDirtyState> dirtyStates = new ConcurrentHashMap<>();

    public DirtySlotInventoryTracker() {
        this(DEFAULT_THROTTLE_TICKS);
    }

    public DirtySlotInventoryTracker(int throttleIntervalTicks) {
        this.throttleIntervalTicks = Math.max(1, throttleIntervalTicks);
    }

    public void markSlotDirty(UUID playerId, int slotIndex) {
        if (slotIndex < 0) {
            markAllDirty(playerId);
            return;
        }
        PlayerDirtyState state = dirtyStates.computeIfAbsent(playerId, k -> new PlayerDirtyState());
        synchronized (state) {
            state.dirtySlots.set(slotIndex);
            state.dirty = true;
        }
    }

    public void markAllDirty(UUID playerId) {
        PlayerDirtyState state = dirtyStates.computeIfAbsent(playerId, k -> new PlayerDirtyState());
        synchronized (state) {
            state.fullScanRequested = true;
            state.dirty = true;
        }
    }

    public void removePlayer(UUID playerId) {
        dirtyStates.remove(playerId);
    }

    public boolean hasPendingWork(UUID playerId) {
        PlayerDirtyState state = dirtyStates.get(playerId);
        if (state == null) {
            return false;
        }
        synchronized (state) {
            return state.dirty;
        }
    }

    /**
     * Flushes dirty players whose throttle window has elapsed.
     *
     * @param currentServerTick current server tick counter
     * @param evaluator         callback receiving {@code (playerId, dirtySlotsSnapshot)} where a {@code null}
     *                          BitSet indicates a full inventory check was requested
     * @return number of players actually evaluated on this tick
     */
    public int flushDue(long currentServerTick, BiConsumer<UUID, BitSet> evaluator) {
        int evaluated = 0;
        for (Map.Entry<UUID, PlayerDirtyState> entry : dirtyStates.entrySet()) {
            UUID playerId = entry.getKey();
            PlayerDirtyState state = entry.getValue();
            BitSet snapshot = null;
            boolean shouldRun = false;
            synchronized (state) {
                if (state.dirty && (currentServerTick - state.lastEvaluatedTick >= throttleIntervalTicks)) {
                    shouldRun = true;
                    state.lastEvaluatedTick = currentServerTick;
                    state.dirty = false;
                    if (!state.fullScanRequested) {
                        snapshot = (BitSet) state.dirtySlots.clone();
                    }
                    state.fullScanRequested = false;
                    state.dirtySlots.clear();
                }
            }
            if (shouldRun) {
                evaluator.accept(playerId, snapshot);
                evaluated++;
            }
        }
        return evaluated;
    }

    private static final class PlayerDirtyState {
        final BitSet dirtySlots = new BitSet(64);
        boolean fullScanRequested;
        boolean dirty;
        long lastEvaluatedTick = Long.MIN_VALUE / 2;
    }
}
