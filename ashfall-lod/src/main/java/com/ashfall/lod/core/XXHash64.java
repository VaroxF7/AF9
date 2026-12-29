package com.ashfall.lod.core;

/**
 * Clean-room pure-Java 25 implementation of XXHash64 for deterministic section versioning,
 * storage integrity checks, and multiplayer delta sync diffing.
 */
public final class XXHash64 {

    private static final long PRIME64_1 = -7046029288634856825L; // 0x9E3779B185EBCA87
    private static final long PRIME64_2 = -4417276706812531889L; // 0xC2B2AE3D27D4EB4F
    private static final long PRIME64_3 =  1609587929392839161L; // 0x165667B19E3779F9
    private static final long PRIME64_4 = -8796714831421723037L; // 0x85EBCA77C2B2AE63
    private static final long PRIME64_5 =  2870177450012600261L; // 0x27D4EB2F165667C5

    public static final long DEFAULT_SEED = 0x41534846414C4C01L; // "ASHFALL\1"

    private XXHash64() {}

    public static long hashLongs(long[] data) {
        return hashLongs(data, 0, data.length, DEFAULT_SEED);
    }

    public static long hashLongs(long[] data, int offset, int length, long seed) {
        long byteLen = (long) length << 3;
        long h64;
        int idx = offset;
        int end = offset + length;

        if (length >= 4) {
            long v1 = seed + PRIME64_1 + PRIME64_2;
            long v2 = seed + PRIME64_2;
            long v3 = seed;
            long v4 = seed - PRIME64_1;

            int limit = end - 4;
            while (idx <= limit) {
                v1 = round(v1, data[idx]);
                v2 = round(v2, data[idx + 1]);
                v3 = round(v3, data[idx + 2]);
                v4 = round(v4, data[idx + 3]);
                idx += 4;
            }

            h64 = Long.rotateLeft(v1, 1)
                    + Long.rotateLeft(v2, 7)
                    + Long.rotateLeft(v3, 12)
                    + Long.rotateLeft(v4, 18);

            h64 = mergeRound(h64, v1);
            h64 = mergeRound(h64, v2);
            h64 = mergeRound(h64, v3);
            h64 = mergeRound(h64, v4);
        } else {
            h64 = seed + PRIME64_5;
        }

        h64 += byteLen;

        while (idx < end) {
            long k1 = round(0L, data[idx++]);
            h64 ^= k1;
            h64 = Long.rotateLeft(h64, 27) * PRIME64_1 + PRIME64_4;
        }

        return avalanche(h64);
    }

    public static long hashBytes(byte[] data, int offset, int length, long seed) {
        long h64;
        int idx = offset;
        int end = offset + length;

        if (length >= 32) {
            long v1 = seed + PRIME64_1 + PRIME64_2;
            long v2 = seed + PRIME64_2;
            long v3 = seed;
            long v4 = seed - PRIME64_1;

            int limit = end - 32;
            while (idx <= limit) {
                v1 = round(v1, readLongLE(data, idx));
                v2 = round(v2, readLongLE(data, idx + 8));
                v3 = round(v3, readLongLE(data, idx + 16));
                v4 = round(v4, readLongLE(data, idx + 24));
                idx += 32;
            }

            h64 = Long.rotateLeft(v1, 1)
                    + Long.rotateLeft(v2, 7)
                    + Long.rotateLeft(v3, 12)
                    + Long.rotateLeft(v4, 18);
            h64 = mergeRound(h64, v1);
            h64 = mergeRound(h64, v2);
            h64 = mergeRound(h64, v3);
            h64 = mergeRound(h64, v4);
        } else {
            h64 = seed + PRIME64_5;
        }

        h64 += length;

        while (idx + 8 <= end) {
            long k1 = round(0L, readLongLE(data, idx));
            h64 ^= k1;
            h64 = Long.rotateLeft(h64, 27) * PRIME64_1 + PRIME64_4;
            idx += 8;
        }

        if (idx + 4 <= end) {
            long k1 = (readIntLE(data, idx) & 0xFFFFFFFFL) * PRIME64_1;
            h64 ^= k1;
            h64 = Long.rotateLeft(h64, 23) * PRIME64_2 + PRIME64_3;
            idx += 4;
        }

        while (idx < end) {
            h64 ^= (data[idx++] & 0xFFL) * PRIME64_5;
            h64 = Long.rotateLeft(h64, 11) * PRIME64_1;
        }

        return avalanche(h64);
    }

    private static long round(long acc, long input) {
        acc += input * PRIME64_2;
        acc = Long.rotateLeft(acc, 31);
        acc *= PRIME64_1;
        return acc;
    }

    private static long mergeRound(long acc, long val) {
        val = round(0L, val);
        acc ^= val;
        acc = acc * PRIME64_1 + PRIME64_4;
        return acc;
    }

    private static long avalanche(long h64) {
        h64 ^= h64 >>> 33;
        h64 *= PRIME64_2;
        h64 ^= h64 >>> 29;
        h64 *= PRIME64_3;
        h64 ^= h64 >>> 32;
        return h64;
    }

    private static long readLongLE(byte[] buf, int i) {
        return (buf[i] & 0xFFL)
                | ((buf[i + 1] & 0xFFL) << 8)
                | ((buf[i + 2] & 0xFFL) << 16)
                | ((buf[i + 3] & 0xFFL) << 24)
                | ((buf[i + 4] & 0xFFL) << 32)
                | ((buf[i + 5] & 0xFFL) << 40)
                | ((buf[i + 6] & 0xFFL) << 48)
                | ((buf[i + 7] & 0xFFL) << 56);
    }

    private static int readIntLE(byte[] buf, int i) {
        return (buf[i] & 0xFF)
                | ((buf[i + 1] & 0xFF) << 8)
                | ((buf[i + 2] & 0xFF) << 16)
                | ((buf[i + 3] & 0xFF) << 24);
    }
}
