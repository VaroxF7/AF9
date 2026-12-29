package com.ashfall.lod.api;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lock-free global registry allowing optional soft integration between {@code ashfall-lod}
 * and {@code ashfall-upscale} without requiring hard compile-time coupling.
 */
public final class LodDepthProviderRegistry {

    private static final AtomicReference<LodDepthProvider> ACTIVE = new AtomicReference<>();

    private LodDepthProviderRegistry() {}

    public static void register(LodDepthProvider provider) {
        ACTIVE.set(provider);
    }

    public static void unregister(LodDepthProvider provider) {
        ACTIVE.compareAndSet(provider, null);
    }

    public static void clear() {
        ACTIVE.set(null);
    }

    public static Optional<LodDepthProvider> get() {
        return Optional.ofNullable(ACTIVE.get());
    }
}
