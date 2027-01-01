package com.ashfall.lod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Texture with the block pictures, 128 per row, each with its own smaller versions down to one texel.
 */
final class TileAtlas implements AutoCloseable {

    static final int PER_ROW = 128;
    static final int LEVELS = 5;
    private static final int T = BakedBlock.TILE;
    private static final int FIRST_ROWS = 32;
    private static final float[] LINEAR = new float[256];

    static {
        for (int i = 0; i < LINEAR.length; i++) {
            float value = i / 255f;
            LINEAR[i] = value <= 0.04045f ? value / 12.92f : (float) Math.pow((value + 0.055) / 1.055, 2.4);
        }
    }
    /** Size of the atlas for shader packs. It never grows, because the places in it are part of the meshes. */
    private static final int PACK_ROWS = 256;
    static final int PACK_TILES = PACK_ROWS * PER_ROW;

    private final List<BlockTable.Tile> tiles = new ArrayList<>();
    private final ByteBuffer pixels = MemoryUtil.memAlloc(T * T * 4);
    private int rows;
    private GpuTexture texture;
    private GpuTextureView view;

    private final boolean forPacks;

    TileAtlas(boolean forPacks) {
        this.forPacks = forPacks;
        create(forPacks ? PACK_ROWS : FIRST_ROWS);
    }

    /** @return alpha as shader packs expect it, where opaque pictures are just that */
    private static int packAlpha(int alpha, int layer, int level) {
        return switch (layer) {
            case BlockFaces.LAYER_OPAQUE -> 255;
            // Small pictures average holes away, so far plants need more alpha to stay visible.
            case BlockFaces.LAYER_CUTOUT -> Math.min(255, alpha * (4 + level) / 4);
            default -> alpha;
        };
    }

    /** @return the smallest version of a picture, one texel, as shader packs get it */
    static int average(int[] pixels, int layer) {
        for (int edge = T; edge > 1; edge /= 2) {
            pixels = half(pixels, edge, layer != BlockFaces.LAYER_OPAQUE);
        }
        return pixels[0] & 0xFFFFFF | packAlpha(pixels[0] >>> 24, layer, LEVELS - 1) << 24;
    }

    /**
     * Average light of a picture of which only a part takes the biome colour.
     *
     * @param plain  red, green and blue of the part without it
     * @param tinted red, green and blue of the other part
     */
    record Mix(float[] plain, float[] tinted) {

        /** @param pixels an opaque picture, whose alpha says how much of the biome colour a texel takes */
        static Mix of(int[] pixels) {
            float[] plain = new float[3];
            float[] tinted = new float[3];
            for (int pixel : pixels) {
                float share = (pixel >>> 24) / 255f;
                for (int c = 0; c < 3; c++) {
                    float light = LINEAR[pixel >> 16 - c * 8 & 255] / pixels.length;
                    plain[c] += light * (1 - share);
                    tinted[c] += light * share;
                }
            }
            return new Mix(plain, tinted);
        }

        /** @return the average colour, ABGR like {@code tint} */
        int color(int tint) {
            int out = 0xFF000000;
            for (int c = 0; c < 3; c++) {
                out |= shown(plain[c] + tinted[c] * LINEAR[tint >> c * 8 & 255]) << c * 8;
            }
            return out;
        }
    }

    private void create(int newRows) {
        if (view != null) {
            view.close();
            texture.close();
        }
        rows = newRows;
        texture = RenderSystem.getDevice().createTexture(() -> "Ashfall LOD blocks",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, PER_ROW * T, rows * T, 1, LEVELS);
        view = RenderSystem.getDevice().createTextureView(texture);
    }

    int rows() {
        return rows;
    }

    GpuTextureView view() {
        return view;
    }

    void add(List<BlockTable.Tile> added) {
        if (added.isEmpty()) {
            return;
        }
        tiles.addAll(added);
        int needed = rows;
        while (tiles.size() > needed * PER_ROW) {
            needed *= 2;
        }
        if (needed != rows) {
            create(needed);
            added = tiles;
        }
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        for (BlockTable.Tile tile : added) {
            upload(encoder, tile);
        }
    }

    private void upload(CommandEncoder encoder, BlockTable.Tile tile) {
        int[] argb = tile.pixels();
        int edge = T;
        for (int level = 0; level < LEVELS; level++) {
            pixels.clear();
            for (int color : argb) {
                pixels.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (forPacks ? packAlpha(color >>> 24, tile.layer(), level) : color >>> 24));
            }
            pixels.flip();
            encoder.writeToTexture(texture, pixels, level, 0, tile.id() % PER_ROW * edge, tile.id() / PER_ROW * edge, edge, edge);
            if (level + 1 < LEVELS) {
                argb = half(argb, edge, tile.cutout());
                edge /= 2;
            }
        }
    }

    /**
     * Averages 2x2 texels by the light they give, as the game does for its own smaller pictures. Where alpha means a hole, empty texels do not darken the colour of the others.
     */
    static int[] half(int[] in, int edge, boolean cutout) {
        int target = edge / 2;
        int[] out = new int[target * target];
        for (int y = 0; y < target; y++) {
            for (int x = 0; x < target; x++) {
                int a = 0;
                float r = 0;
                float g = 0;
                float b = 0;
                int weights = 0;
                for (int i = 0; i < 4; i++) {
                    int color = in[(y * 2 + (i >> 1)) * edge + x * 2 + (i & 1)];
                    int weight = cutout ? color >>> 24 : 1;
                    a += color >>> 24;
                    r += LINEAR[color >> 16 & 255] * weight;
                    g += LINEAR[color >> 8 & 255] * weight;
                    b += LINEAR[color & 255] * weight;
                    weights += weight;
                }
                if (weights > 0) {
                    out[y * target + x] = (a + 2) / 4 << 24 | shown(r / weights) << 16
                            | shown(g / weights) << 8 | shown(b / weights);
                }
            }
        }
        return out;
    }

    /** @return the colour value, 0..255, that gives this much light */
    private static int shown(float light) {
        return (int) Math.round(255 * (light <= 0.0031308f ? light * 12.92 : 1.055 * Math.pow(light, 1 / 2.4) - 0.055));
    }

    @Override
    public void close() {
        view.close();
        texture.close();
        MemoryUtil.memFree(pixels);
    }
}
