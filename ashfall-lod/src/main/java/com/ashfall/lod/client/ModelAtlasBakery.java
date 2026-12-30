package com.ashfall.lod.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Clean-room mip-filtered block &amp; fluid texture atlas bakery for Minecraft 26.4 models.
 *
 * <p>Extracts 6-face albedo tiles into a power-of-2 RGBA8 atlas with full mipmap pyramid and
 * applies <strong>leaf hole-fill</strong> (alpha-weighted edge dilation + interior hole fill on
 * mip levels) so cutout foliage and distant forests appear lush and continuous at 512 chunks.
 */
public final class ModelAtlasBakery {

    public static final int TILE_SIZE = 16;
    public static final int MATERIAL_GPU_BYTES = 112; // 6 * vec4 (96B) + 1 * vec4 tintAndFlags (16B)

    public static final int FLAG_WATER_TINT = 1 << 0;
    public static final int FLAG_FOLIAGE_TINT = 1 << 1;
    public static final int FLAG_CUTOUT_LEAF = 1 << 2;
    public static final int FLAG_EMISSIVE = 1 << 3;

    private final int tileSize;
    private final boolean enableLeafHoleFill;
    private final List<ModelEntry> models = new ArrayList<>();

    public ModelAtlasBakery(boolean enableLeafHoleFill) {
        this(TILE_SIZE, enableLeafHoleFill);
    }

    public ModelAtlasBakery(int tileSize, boolean enableLeafHoleFill) {
        if (tileSize <= 0 || (tileSize & (tileSize - 1)) != 0) {
            throw new IllegalArgumentException("tileSize must be a power of 2");
        }
        this.tileSize = tileSize;
        this.enableLeafHoleFill = enableLeafHoleFill;
        // Model 0 is reserved for AIR
        models.add(new ModelEntry("minecraft:air", new int[6][], 0xFFFFFF, 0));
    }

    /**
     * Registers a block or fluid model with 6 per-face RGBA8 tiles (order: +Y, -Y, +Z, -Z, +X, -X).
     *
     * @return assigned 16-bit modelId (1..65535).
     */
    public int registerModel(String blockId, int[][] faceRgbaTiles, int baseTintRgb, int materialFlags) {
        if (faceRgbaTiles == null || faceRgbaTiles.length != 6) {
            throw new IllegalArgumentException("Expected 6 face tiles for " + blockId);
        }
        int expectedPixels = tileSize * tileSize;
        int[][] processed = new int[6][];
        boolean holeFill = enableLeafHoleFill && (materialFlags & FLAG_CUTOUT_LEAF) != 0;

        for (int f = 0; f < 6; f++) {
            int[] src = faceRgbaTiles[f];
            if (src == null || src.length != expectedPixels) {
                throw new IllegalArgumentException("Face " + f + " of " + blockId + " must have " + expectedPixels + " pixels");
            }
            processed[f] = holeFill ? applyLeafHoleFill(src, tileSize) : src.clone();
        }
        int id = models.size();
        models.add(new ModelEntry(blockId, processed, baseTintRgb, materialFlags));
        return id;
    }

    /**
     * Registers a uniform-face block model (all 6 faces share the same RGBA8 tile).
     */
    public int registerCubeAll(String blockId, int[] rgbaTile, int baseTintRgb, int materialFlags) {
        return registerModel(
                blockId,
                new int[][] { rgbaTile, rgbaTile, rgbaTile, rgbaTile, rgbaTile, rgbaTile },
                baseTintRgb,
                materialFlags
        );
    }

    /**
     * Clean-room leaf hole-fill: computes the alpha-weighted average color of opaque texels
     * and fills transparent interior cutouts with solid dilated foliage color (boosted alpha)
     * so distant LOD leaf mipmaps stay dense instead of disappearing to sub-pixel holes.
     */
    public static int[] applyLeafHoleFill(int[] rgba, int size) {
        int[] out = rgba.clone();
        long sumR = 0, sumG = 0, sumB = 0, weightSum = 0;
        for (int px : rgba) {
            int a = (px >>> 24) & 0xFF;
            if (a >= 128) {
                sumR += ((px >>> 16) & 0xFF) * (long) a;
                sumG += ((px >>> 8) & 0xFF) * (long) a;
                sumB += (px & 0xFF) * (long) a;
                weightSum += a;
            }
        }
        if (weightSum == 0) {
            return out;
        }
        int avgR = (int) (sumR / weightSum);
        int avgG = (int) (sumG / weightSum);
        int avgB = (int) (sumB / weightSum);
        // Slightly darken filled interior holes to simulate ambient self-shadowing inside canopies
        int fillR = (avgR * 215) >>> 8;
        int fillG = (avgG * 215) >>> 8;
        int fillB = (avgB * 215) >>> 8;
        int fillPixel = (0xFF << 24) | (fillR << 16) | (fillG << 8) | fillB;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int idx = y * size + x;
                int a = (rgba[idx] >>> 24) & 0xFF;
                if (a < 128) {
                    // Prefer 4-neighbor opaque average when available, else canopy average
                    int nr = 0, ng = 0, nb = 0, nc = 0;
                    int[] dx = {-1, 1, 0, 0};
                    int[] dy = {0, 0, -1, 1};
                    for (int k = 0; k < 4; k++) {
                        int nx = (x + dx[k] + size) % size;
                        int ny = (y + dy[k] + size) % size;
                        int np = rgba[ny * size + nx];
                        if (((np >>> 24) & 0xFF) >= 128) {
                            nr += (np >>> 16) & 0xFF;
                            ng += (np >>> 8) & 0xFF;
                            nb += np & 0xFF;
                            nc++;
                        }
                    }
                    if (nc > 0) {
                        out[idx] = (0xFF << 24)
                                | (((nr / nc * 230) >>> 8) << 16)
                                | (((ng / nc * 230) >>> 8) << 8)
                                | ((nb / nc * 230) >>> 8);
                    } else {
                        out[idx] = fillPixel;
                    }
                }
            }
        }
        return out;
    }

    /**
     * Bakes all registered models into a power-of-2 atlas with full mipmap pyramid and
     * packed GPU {@code ModelMaterial} SSBO byte buffer.
     */
    public BakedAtlas bake() {
        int totalTiles = Math.max(1, (models.size() - 1) * 6);
        int tilesPerSide = 1;
        while (tilesPerSide * tilesPerSide < totalTiles) {
            tilesPerSide <<= 1;
        }
        int atlasDim = tilesPerSide * tileSize;
        int[] baseMip = new int[atlasDim * atlasDim];

        ByteBuffer matSsbo = ByteBuffer.allocate(models.size() * MATERIAL_GPU_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        // Write empty material 0 (AIR)
        for (int i = 0; i < MATERIAL_GPU_BYTES / 4; i++) {
            matSsbo.putFloat(0f);
        }

        float invTiles = 1.0f / tilesPerSide;
        int tileCursor = 0;
        for (int mIdx = 1; mIdx < models.size(); mIdx++) {
            ModelEntry entry = models.get(mIdx);
            for (int f = 0; f < 6; f++) {
                int tx = tileCursor % tilesPerSide;
                int ty = tileCursor / tilesPerSide;
                tileCursor++;

                int[] tile = entry.faceTiles[f];
                int dstBaseX = tx * tileSize;
                int dstBaseY = ty * tileSize;
                for (int y = 0; y < tileSize; y++) {
                    System.arraycopy(tile, y * tileSize, baseMip, (dstBaseY + y) * atlasDim + dstBaseX, tileSize);
                }

                // UV rect (inset by 0.25 texel to prevent atlas bleeding across mip boundaries)
                float pad = 0.25f / atlasDim;
                matSsbo.putFloat(tx * invTiles + pad);
                matSsbo.putFloat(ty * invTiles + pad);
                matSsbo.putFloat(invTiles - 2.0f * pad);
                matSsbo.putFloat(invTiles - 2.0f * pad);
            }
            float r = ((entry.baseTintRgb >>> 16) & 0xFF) / 255.0f;
            float g = ((entry.baseTintRgb >>> 8) & 0xFF) / 255.0f;
            float b = (entry.baseTintRgb & 0xFF) / 255.0f;
            matSsbo.putFloat(r);
            matSsbo.putFloat(g);
            matSsbo.putFloat(b);
            matSsbo.putFloat((float) entry.materialFlags);
        }

        List<int[]> mipChain = buildMipChain(baseMip, atlasDim);
        return new BakedAtlas(atlasDim, mipChain, matSsbo.array(), models.size());
    }

    private static List<int[]> buildMipChain(int[] base, int baseDim) {
        List<int[]> mips = new ArrayList<>();
        mips.add(base);
        int dim = baseDim;
        int[] prev = base;
        while (dim > 1) {
            int nextDim = dim >>> 1;
            int[] next = new int[nextDim * nextDim];
            for (int y = 0; y < nextDim; y++) {
                for (int x = 0; x < nextDim; x++) {
                    int p00 = prev[(y * 2) * dim + (x * 2)];
                    int p10 = prev[(y * 2) * dim + (x * 2 + 1)];
                    int p01 = prev[(y * 2 + 1) * dim + (x * 2)];
                    int p11 = prev[(y * 2 + 1) * dim + (x * 2 + 1)];
                    next[y * nextDim + x] = averageAlphaWeighted(p00, p10, p01, p11);
                }
            }
            mips.add(next);
            prev = next;
            dim = nextDim;
        }
        return List.copyOf(mips);
    }

    private static int averageAlphaWeighted(int p0, int p1, int p2, int p3) {
        int[] ps = { p0, p1, p2, p3 };
        int sumA = 0, sumR = 0, sumG = 0, sumB = 0, weight = 0;
        for (int p : ps) {
            int a = (p >>> 24) & 0xFF;
            sumA += a;
            if (a > 0) {
                sumR += ((p >>> 16) & 0xFF) * a;
                sumG += ((p >>> 8) & 0xFF) * a;
                sumB += (p & 0xFF) * a;
                weight += a;
            }
        }
        int outA = sumA >>> 2;
        if (weight == 0) {
            return 0;
        }
        return (outA << 24) | ((sumR / weight) << 16) | ((sumG / weight) << 8) | (sumB / weight);
    }

    private record ModelEntry(String blockId, int[][] faceTiles, int baseTintRgb, int materialFlags) {}

    public record BakedAtlas(int atlasSize, List<int[]> mipLevels, byte[] materialSsboBytes, int modelCount) {
        public int mipCount() {
            return mipLevels.size();
        }
    }
}
