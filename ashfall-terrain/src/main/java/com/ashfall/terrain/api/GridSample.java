package com.ashfall.terrain.api;

/**
 * Flat primitive-array batch sample of a {@code sizeX x sizeZ} grid at spacing {@code step} blocks,
 * indexed as {@code z * sizeX + x}. Designed for zero per-column object allocation inside
 * {@code ashfall-lod} multi-threaded LOD section generation.
 */
public record GridSample(
        int originBlockX,
        int originBlockZ,
        int step,
        int sizeX,
        int sizeZ,
        int[] surfaceY,
        int[] waterSurfaceY,
        String[] biomeIds,
        String[] surfaceRockIds,
        String[] topBlockIds,
        byte[] hydrologyKinds,
        byte[] flowDirs,
        int[] hydrologyBedY,
        float[] discharge
) {
    public int index(int gx, int gz) {
        return gz * sizeX + gx;
    }

    public int totalCells() {
        return sizeX * sizeZ;
    }
}
