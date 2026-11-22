package me.cortex.voxy.seedgen.terrain;

import net.minecraft.util.RandomSource;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.function.BiConsumer;

/**
 * Pure deterministic helpers ensuring DynamicTrees places identical tree positions, species,
 * spawn decisions, rotations, and JoCode shapes across SeedGen's parallel {@link RealChunkPipeline}
 * workers, C2ME worldgen workers, and real server chunk generation.
 */
public final class DynamicTreeDeterminism {
    private static volatile Method levelContextSeedMethod;
    private static volatile boolean levelContextSeedResolved;

    private DynamicTreeDeterminism() {}

    /**
     * SplitMix64 avalanche hash mixing world seed and block coordinates into an order-independent,
     * thread-safe seed for deterministic tree species, chance, rotation, and JoCode selection.
     */
    public static long mixTreeSeed(long worldSeed, int x, int y, int z) {
        long h = worldSeed;
        h ^= (long) x * 0x9E3779B97F4A7C15L;
        h = Long.rotateLeft(h, 27) * 0xBF58476D1CE4E5B9L;
        h ^= (long) z * 0x94D049BB133111EBL;
        h = Long.rotateLeft(h, 31) * 0x9E3779B97F4A7C15L;
        h ^= (long) y * 0x517CC1B727220A95L;
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        return h;
    }

    public static RandomSource createTreeRandom(long worldSeed, int x, int y, int z) {
        return RandomSource.create(mixTreeSeed(worldSeed, x, y, z));
    }

    /**
     * Reads {@code LevelContext.seed()} via cached reflection so optional {@code @Pseudo} mixins
     * need zero compile-time dependency on DynamicTrees.
     */
    public static long extractLevelContextSeed(Object levelContext) {
        if (levelContext == null) {
            return 0L;
        }
        Method m = levelContextSeedMethod;
        if (m == null && !levelContextSeedResolved) {
            try {
                m = levelContext.getClass().getMethod("seed");
                levelContextSeedMethod = m;
            } catch (Throwable ignored) {
            } finally {
                levelContextSeedResolved = true;
            }
        }
        if (m != null) {
            try {
                Object val = m.invoke(levelContext);
                if (val instanceof Long l) {
                    return l;
                }
            } catch (Throwable ignored) {
            }
        }
        return 0L;
    }

    /**
     * Bounded FIFO retention queue for DynamicTrees' 16-byte per-chunk {@code PoissonDiscChunkSet} entries.
     * Retaining evicted SeedGen chunks' Poisson discs in {@code LevelPoissonDiscProvider} ensures that
     * when the real server later generates those chunks, DynamicTrees places trees at the exact same
     * {@code (x, z)} coordinates as the LODs instead of regenerating shifted discs.
     */
    public static final class PoissonRetentionQueue {
        private final int maxEntries;
        private final LinkedHashSet<Long> entries;

        public PoissonRetentionQueue(int maxEntries) {
            this.maxEntries = Math.max(0, maxEntries);
            this.entries = new LinkedHashSet<>(Math.min(4096, Math.max(16, this.maxEntries)));
        }

        public static long pack(int cx, int cz) {
            return ((long) cx & 0xFFFFFFFFL) | (((long) cz & 0xFFFFFFFFL) << 32);
        }

        public static int unpackX(long key) {
            return (int) key;
        }

        public static int unpackZ(long key) {
            return (int) (key >>> 32);
        }

        /**
         * Records chunk {@code (cx, cz)} as retained; only invokes {@code onPrune} on the oldest
         * chunk(s) if the retention cap is exceeded.
         */
        public void retain(int cx, int cz, BiConsumer<Integer, Integer> onPrune) {
            if (maxEntries <= 0) {
                if (onPrune != null) {
                    onPrune.accept(cx, cz);
                }
                return;
            }
            long evictedKey = 0L;
            boolean hasEvicted = false;
            synchronized (entries) {
                long key = pack(cx, cz);
                if (entries.remove(key)) {
                    entries.add(key);
                    return;
                }
                entries.add(key);
                if (entries.size() > maxEntries) {
                    var it = entries.iterator();
                    if (it.hasNext()) {
                        evictedKey = it.next();
                        it.remove();
                        hasEvicted = true;
                    }
                }
            }
            if (hasEvicted && onPrune != null) {
                onPrune.accept(unpackX(evictedKey), unpackZ(evictedKey));
            }
        }

        public int size() {
            synchronized (entries) {
                return entries.size();
            }
        }

        public void clear() {
            synchronized (entries) {
                entries.clear();
            }
        }
    }
}
