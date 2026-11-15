package me.cortex.voxy.common.util;

/** Java 17 replacements for Long.expand / Long.compress (Java 19+), i.e. software PDEP / PEXT. */
public final class Bits {
    private Bits() {}

    public static long expand(long i, long mask) {
        long result = 0;
        for (long bit = 1; mask != 0; bit <<= 1) {
            long lowest = mask & -mask;
            if ((i & bit) != 0) result |= lowest;
            mask &= mask - 1;
        }
        return result;
    }

    public static long compress(long i, long mask) {
        long result = 0;
        for (long bit = 1; mask != 0; bit <<= 1) {
            long lowest = mask & -mask;
            if ((i & lowest) != 0) result |= bit;
            mask &= mask - 1;
        }
        return result;
    }

    public static int expand(int i, int mask) {
        return (int) expand(i & 0xFFFFFFFFL, mask & 0xFFFFFFFFL);
    }

    public static int compress(int i, int mask) {
        return (int) compress(i & 0xFFFFFFFFL, mask & 0xFFFFFFFFL);
    }
}
