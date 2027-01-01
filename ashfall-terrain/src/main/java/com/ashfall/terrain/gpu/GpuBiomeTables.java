package com.ashfall.terrain.gpu;

/**
 * What the GPU biome pick ({@code biome_tree.cl}) needs besides the noise: the palette index of every biome the pick names directly (-1: absent), the
 * pools (start offsets, palette index, climate and flags of every entry) and the rare-patch flag of every palette entry. Plain data, built by
 * {@code TerraBiomeSource.gpuBiomeData()}.
 */
public record GpuBiomeTables(int[] slots, int[] poolStart, int[] entIdx, float[] entT, float[] entR, int[] entFlags, int[] rareOk, boolean continental) {}
