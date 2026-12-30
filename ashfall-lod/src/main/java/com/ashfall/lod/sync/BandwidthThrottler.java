package com.ashfall.lod.sync;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Per-player token-bucket bandwidth throttler enforcing configurable {@code maxKbpsPerPlayer}.
 */
public final class BandwidthThrottler {

    private final LongSupplier clockNanos;
    private volatile double bytesPerSecond;
    private volatile double burstBytes;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public BandwidthThrottler(int maxKbpsPerPlayer) {
        this(maxKbpsPerPlayer, System::nanoTime);
    }

    public BandwidthThrottler(int maxKbpsPerPlayer, LongSupplier clockNanos) {
        this.clockNanos = clockNanos;
        setMaxKbpsPerPlayer(maxKbpsPerPlayer);
    }

    public void setMaxKbpsPerPlayer(int maxKbpsPerPlayer) {
        double bps = (Math.max(16, maxKbpsPerPlayer) * 1000.0) / 8.0; // kilobits/sec -> bytes/sec
        this.bytesPerSecond = bps;
        this.burstBytes = Math.max(16_384.0, bps * 1.5); // allow 1.5s burst or at least 16 KiB
    }

    /**
     * Attempts to consume {@code bytes} from the player's token bucket.
     *
     * @return {@code true} if allowed to transmit immediately, {@code false} if throttled.
     */
    public boolean tryConsume(String playerId, int bytes) {
        if (bytes <= 0) {
            return true;
        }
        long now = clockNanos.getAsLong();
        Bucket bucket = buckets.computeIfAbsent(playerId, id -> new Bucket(burstBytes, now));
        synchronized (bucket) {
            refill(bucket, now);
            if (bucket.tokens >= bytes) {
                bucket.tokens -= bytes;
                return true;
            }
            return false;
        }
    }

    public double availableBytes(String playerId) {
        long now = clockNanos.getAsLong();
        Bucket bucket = buckets.computeIfAbsent(playerId, id -> new Bucket(burstBytes, now));
        synchronized (bucket) {
            refill(bucket, now);
            return bucket.tokens;
        }
    }

    public void removePlayer(String playerId) {
        buckets.remove(playerId);
    }

    private void refill(Bucket bucket, long nowNanos) {
        long elapsed = Math.max(0L, nowNanos - bucket.lastRefillNanos);
        if (elapsed > 0L) {
            double added = (elapsed / 1_000_000_000.0) * bytesPerSecond;
            bucket.tokens = Math.min(burstBytes, bucket.tokens + added);
            bucket.lastRefillNanos = nowNanos;
        }
    }

    private static final class Bucket {
        double tokens;
        long lastRefillNanos;

        Bucket(double initialTokens, long nowNanos) {
            this.tokens = initialTokens;
            this.lastRefillNanos = nowNanos;
        }
    }
}
