package com.ashfall.lod.render;

import com.ashfall.lod.world.LodPalette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Looks of all block states used so far, baked the first time a mesh needs them.
 *
 * <p>The mesh threads read it without locks. The render thread picks up new pictures and face entries with
 * {@link #takeNewTiles} and {@link #takeNewFaces}.
 */
final class BlockTable {

    /** Per face: 16 bit tile, 6 bit inset, 4 bit tint, 1 bit "not shaded", 4 bit emission, 1 bit "fluid". */
    private static final int INSET_SHIFT = 16;
    private static final int TINT_SHIFT = 22;
    private static final int UNSHADED_BIT = 1 << 26;
    private static final int EMISSION_SHIFT = 27;
    private static final int FLUID_BIT = 1 << 31;
    private static final int MAX_TILES = 1 << 16;

    private record Picture(int[] pixels, boolean cutout) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Picture picture && picture.cutout == cutout && Arrays.equals(picture.pixels, pixels);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(pixels) * 31 + (cutout ? 1 : 0);
        }
    }

    /** One 16x16 picture. {@code cutout} says that alpha means "hole" and must be kept when it is made smaller. */
    record Tile(int id, int[] pixels, boolean cutout) {}

    record FaceEntry(int index, int data) {}

    private final LodPalette palette;
    private final BlockBaker baker;
    private final Map<Picture, Integer> tileIds = new HashMap<>();
    private volatile BakedBlock[] blocks = new BakedBlock[256];
    private List<Tile> newTiles = new ArrayList<>();
    private List<FaceEntry> newFaces = new ArrayList<>();

    BlockTable(LodPalette palette, BlockBaker baker) {
        this.palette = palette;
        this.baker = baker;
        // Model 0 is air and never drawn, so its faces are used for the dark lids in front of unlit caves.
        int[] pixels = new int[BakedBlock.TILE * BakedBlock.TILE];
        Arrays.fill(pixels, 0x00606060);
        BakedBlock.Face lid = new BakedBlock.Face(pixels, 0, BlockFaces.LAYER_OPAQUE, 0, true, 0);
        BakedBlock.Face[] lids = new BakedBlock.Face[BlockFaces.COUNT];
        Arrays.fill(lids, lid);
        publish(0, new BakedBlock(lids, false, false, 0));
    }

    BakedBlock get(int model) {
        BakedBlock[] all = blocks;
        BakedBlock block = model < all.length ? all[model] : null;
        return block != null ? block : bake(model);
    }

    private synchronized BakedBlock bake(int model) {
        if (model < blocks.length && blocks[model] != null) {
            return blocks[model];
        }
        BakedBlock block = baker.bake(palette.state(model));
        publish(model, block);
        return block;
    }

    private synchronized void publish(int model, BakedBlock block) {
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            BakedBlock.Face look = block.faces()[face];
            if (look != null) {
                newFaces.add(new FaceEntry(model * BlockFaces.COUNT + face, tile(look)
                        | look.inset() << INSET_SHIFT
                        | look.tint() << TINT_SHIFT
                        | (look.shaded() ? 0 : UNSHADED_BIT)
                        | look.emission() << EMISSION_SHIFT
                        | (block.fluid() != 0 ? FLUID_BIT : 0)));
            }
        }
        BakedBlock[] all = blocks;
        if (model >= all.length) {
            all = Arrays.copyOf(all, Math.max(model + 1, all.length * 2));
        } else {
            all = all.clone();
        }
        all[model] = block;
        blocks = all;
    }

    private int tile(BakedBlock.Face face) {
        boolean cutout = face.layer() != BlockFaces.LAYER_OPAQUE;
        Picture picture = new Picture(face.pixels(), cutout);
        Integer known = tileIds.get(picture);
        if (known != null) {
            return known;
        }
        int id = tileIds.size();
        if (id >= MAX_TILES) {
            return 0;
        }
        tileIds.put(picture, id);
        newTiles.add(new Tile(id, face.pixels(), cutout));
        return id;
    }

    synchronized List<Tile> takeNewTiles() {
        List<Tile> out = newTiles;
        newTiles = new ArrayList<>();
        return out;
    }

    synchronized List<FaceEntry> takeNewFaces() {
        List<FaceEntry> out = newFaces;
        newFaces = new ArrayList<>();
        return out;
    }
}
