package com.ashfall.lod.vk;

import java.util.Arrays;

/**
 * Clean-room Sodium 0.9.4+ visible-section mask hook.
 *
 * <p>Builds a compact GPU-ready uint32 bitset marking which L0 32x32x32 sections are currently
 * rendered by Sodium's vanilla chunk graph so Ashfall's task/compute cull shaders suppress
 * overlapping L0 LOD meshlets cleanly with zero z-fighting.
 */
public final class SodiumCompatBridge {

    public static final String SODIUM_RENDERER_CLASS = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer";

    private final boolean sodiumDetected;
    private final int gridDim; // toroidal chunk-mask grid side (power of 2)
    private final int[] visibleBitset;

    public SodiumCompatBridge() {
        this(detectSodiumPresent(), 64);
    }

    public SodiumCompatBridge(boolean sodiumDetected, int gridDim) {
        if (gridDim <= 0 || (gridDim & (gridDim - 1)) != 0) {
            throw new IllegalArgumentException("gridDim must be a power of 2");
        }
        this.sodiumDetected = sodiumDetected;
        this.gridDim = gridDim;
        int totalBits = gridDim * gridDim;
        this.visibleBitset = new int[(totalBits + 31) >>> 5];
    }

    private static boolean detectSodiumPresent() {
        try {
            Class.forName(SODIUM_RENDERER_CLASS, false, SodiumCompatBridge.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    public boolean isSodiumDetected() {
        return sodiumDetected;
    }

    public void clearMask() {
        Arrays.fill(visibleBitset, 0);
    }

    public int bitIndex(int l0SectionX, int l0SectionZ) {
        int mask = gridDim - 1;
        return ((l0SectionZ & mask) * gridDim) | (l0SectionX & mask);
    }

    public void markVanillaSectionVisible(int l0SectionX, int l0SectionZ) {
        int bit = bitIndex(l0SectionX, l0SectionZ);
        visibleBitset[bit >>> 5] |= (1 << (bit & 31));
    }

    public boolean isVanillaSectionVisible(int l0SectionX, int l0SectionZ) {
        int bit = bitIndex(l0SectionX, l0SectionZ);
        return ((visibleBitset[bit >>> 5] >>> (bit & 31)) & 1) != 0;
    }

    public int[] rawBitset() {
        return visibleBitset;
    }
}
