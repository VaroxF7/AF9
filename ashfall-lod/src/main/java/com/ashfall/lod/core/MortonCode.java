package com.ashfall.lod.core;

/**
 * 3D Morton (Z-order) space-filling curve encoding for spatial locality of quads within
 * 16/32-quad GPU meshlets. Supports 10-bit coordinates (0..1023) -> 30-bit Morton code.
 */
public final class MortonCode {

    private MortonCode() {}

    public static int encode3D(int x, int y, int z) {
        return part1By2(x & 0x3FF) | (part1By2(y & 0x3FF) << 1) | (part1By2(z & 0x3FF) << 2);
    }

    public static int decodeX(int code) {
        return compact1By2(code);
    }

    public static int decodeY(int code) {
        return compact1By2(code >>> 1);
    }

    public static int decodeZ(int code) {
        return compact1By2(code >>> 2);
    }

    private static int part1By2(int n) {
        n &= 0x000003FF;
        n = (n ^ (n << 16)) & 0xFF0000FF;
        n = (n ^ (n << 8))  & 0x0300F00F;
        n = (n ^ (n << 4))  & 0x030C30C3;
        n = (n ^ (n << 2))  & 0x09249249;
        return n;
    }

    private static int compact1By2(int n) {
        n &= 0x09249249;
        n = (n ^ (n >>> 2))  & 0x030C30C3;
        n = (n ^ (n >>> 4))  & 0x0300F00F;
        n = (n ^ (n >>> 8))  & 0xFF0000FF;
        n = (n ^ (n >>> 16)) & 0x000003FF;
        return n;
    }
}
