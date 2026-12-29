package com.ashfall.lod.core;

import java.util.Arrays;

/**
 * Toroidal 2D biome water &amp; foliage tint map wrapping around the camera's world coordinates.
 *
 * <p>Avoids per-frame texture reallocations as the player travels across biomes: only newly
 * exposed edge strips are re-sampled when the toroidal origin shifts, and the backing ARGB buffer
 * can be uploaded directly to a Vulkan {@code R8G8B8A8_UNORM} clipmap texture.
 */
public final class WaterTintMap {

    public static final int DEFAULT_SIZE = 256; // 256x256 cells (power of 2)

    private final int size;
    private final int mask;
    private final int cellSizeBlocks;
    private final int[] waterArgb;
    private final int[] foliageArgb;
    private int centerCellX;
    private int centerCellZ;
    private boolean initialized;
    private boolean dirty;

    public WaterTintMap(int size, int cellSizeBlocks) {
        if (size <= 0 || (size & (size - 1)) != 0) {
            throw new IllegalArgumentException("Toroidal WaterTintMap size must be a power of 2, got " + size);
        }
        if (cellSizeBlocks <= 0) {
            throw new IllegalArgumentException("cellSizeBlocks must be > 0");
        }
        this.size = size;
        this.mask = size - 1;
        this.cellSizeBlocks = cellSizeBlocks;
        this.waterArgb = new int[size * size];
        this.foliageArgb = new int[size * size];
        Arrays.fill(waterArgb, 0xFF3F76E4);   // Default vanilla ocean blue
        Arrays.fill(foliageArgb, 0xFF77AB2F); // Default plains grass green
        this.dirty = true;
    }

    public int size() {
        return size;
    }

    public int cellSizeBlocks() {
        return cellSizeBlocks;
    }

    public int centerCellX() {
        return centerCellX;
    }

    public int centerCellZ() {
        return centerCellZ;
    }

    public void setTintAtWorld(int blockX, int blockZ, int waterColorRgb, int foliageColorRgb) {
        int cx = Math.floorDiv(blockX, cellSizeBlocks);
        int cz = Math.floorDiv(blockZ, cellSizeBlocks);
        setTintAtCell(cx, cz, waterColorRgb, foliageColorRgb);
    }

    public void setTintAtCell(int cellX, int cellZ, int waterColorRgb, int foliageColorRgb) {
        int idx = toroidalIndex(cellX, cellZ);
        waterArgb[idx] = 0xFF000000 | (waterColorRgb & 0x00FFFFFF);
        foliageArgb[idx] = 0xFF000000 | (foliageColorRgb & 0x00FFFFFF);
        dirty = true;
    }

    public int getWaterTintAtWorld(int blockX, int blockZ) {
        int cx = Math.floorDiv(blockX, cellSizeBlocks);
        int cz = Math.floorDiv(blockZ, cellSizeBlocks);
        return waterArgb[toroidalIndex(cx, cz)];
    }

    public int getFoliageTintAtWorld(int blockX, int blockZ) {
        int cx = Math.floorDiv(blockX, cellSizeBlocks);
        int cz = Math.floorDiv(blockZ, cellSizeBlocks);
        return foliageArgb[toroidalIndex(cx, cz)];
    }

    /**
     * Smoothly updates toroidal window center and populates any newly entered cells via {@code sampler}.
     *
     * @return number of cells updated.
     */
    public int recenter(int cameraBlockX, int cameraBlockZ, TintSampler sampler) {
        int newCx = Math.floorDiv(cameraBlockX, cellSizeBlocks);
        int newCz = Math.floorDiv(cameraBlockZ, cellSizeBlocks);
        int dx = newCx - centerCellX;
        int dz = newCz - centerCellZ;
        if (initialized && dx == 0 && dz == 0 && !dirty) {
            return 0;
        }

        int half = size >>> 1;
        int updated = 0;

        if (!initialized || Math.abs(dx) >= size || Math.abs(dz) >= size) {
            // Full refresh
            for (int cz = newCz - half; cz < newCz + half; cz++) {
                for (int cx = newCx - half; cx < newCx + half; cx++) {
                    sampleIntoCell(cx, cz, sampler);
                    updated++;
                }
            }
            initialized = true;
        } else {
            // Incremental toroidal strip update along X
            if (dx != 0) {
                int xStart = dx > 0 ? (centerCellX + half) : (newCx - half);
                int xEnd = dx > 0 ? (newCx + half) : (centerCellX - half);
                for (int cz = newCz - half; cz < newCz + half; cz++) {
                    for (int cx = xStart; cx < xEnd; cx++) {
                        sampleIntoCell(cx, cz, sampler);
                        updated++;
                    }
                }
            }
            // Incremental toroidal strip update along Z
            if (dz != 0) {
                int zStart = dz > 0 ? (centerCellZ + half) : (newCz - half);
                int zEnd = dz > 0 ? (newCz + half) : (centerCellZ - half);
                for (int cz = zStart; cz < zEnd; cz++) {
                    for (int cx = newCx - half; cx < newCx + half; cx++) {
                        sampleIntoCell(cx, cz, sampler);
                        updated++;
                    }
                }
            }
        }

        this.centerCellX = newCx;
        this.centerCellZ = newCz;
        if (updated > 0) {
            this.dirty = true;
        }
        return updated;
    }

    private void sampleIntoCell(int cellX, int cellZ, TintSampler sampler) {
        int wx = cellX * cellSizeBlocks + (cellSizeBlocks >>> 1);
        int wz = cellZ * cellSizeBlocks + (cellSizeBlocks >>> 1);
        int idx = toroidalIndex(cellX, cellZ);
        waterArgb[idx] = 0xFF000000 | (sampler.sampleWaterRgb(wx, wz) & 0x00FFFFFF);
        foliageArgb[idx] = 0xFF000000 | (sampler.sampleFoliageRgb(wx, wz) & 0x00FFFFFF);
    }

    public int toroidalIndex(int cellX, int cellZ) {
        return ((cellZ & mask) * size) + (cellX & mask);
    }

    public int[] waterTextureArgb() {
        return waterArgb;
    }

    public int[] foliageTextureArgb() {
        return foliageArgb;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void clearDirty() {
        this.dirty = false;
    }

    public interface TintSampler {
        int sampleWaterRgb(int worldBlockX, int worldBlockZ);
        int sampleFoliageRgb(int worldBlockX, int worldBlockZ);
    }
}
