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
    /** The tinted part of an opaque picture. */
    static final int LAYER_OVERLAY = 3;

    private record Picture(int[] pixels, int layer) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Picture picture && picture.layer == layer && Arrays.equals(picture.pixels, pixels);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(pixels) * 31 + layer;
        }
    }

    /** One 16x16 picture. {@code layer} is that of {@link BlockFaces}, or {@link #LAYER_OVERLAY}. */
    record Tile(int id, int[] pixels, int layer) {
        /** @return whether alpha means "hole" and must be kept when the picture is made smaller */
        boolean cutout() {
            return layer != BlockFaces.LAYER_OPAQUE;
        }
    }

    /**
     * Pictures of a face for shader packs, which cannot take a biome colour for a part of a picture.
     *
     * @param tile    the picture itself
     * @param overlay the part of it that takes the biome colour, -1 if that is all or nothing
     * @param plain   a picture that only has the average colour, for {@link MeshBuilder#FAR} meshes. White with an overlay
     * @param mixed   the average colour of a face with an overlay, else {@code null}
     */
    record PackFace(int tile, int overlay, int plain, TileAtlas.Mix mixed) {}

    record FaceEntry(int index, int data) {}

    private final LodPalette palette;
    private final BlockBaker baker;
    private final Map<Picture, Integer> tileIds = new HashMap<>();
    private volatile BakedBlock[] blocks = new BakedBlock[256];
    /** Only filled for shader packs. */
    private volatile PackFace[] packFaces;
    private final int maxTiles;
    private List<Tile> newTiles = new ArrayList<>();
    private List<FaceEntry> newFaces = new ArrayList<>();

    BlockTable(LodPalette palette, BlockBaker baker, boolean forPacks) {
        this.packFaces = forPacks ? new PackFace[256 * BlockFaces.COUNT] : null;
        this.maxTiles = forPacks ? TileAtlas.PACK_TILES : MAX_TILES;
        this.palette = palette;
        this.baker = baker;
        // Model 0 is air and never drawn, so its faces are used for the dark lids in front of unlit caves.
        int[] pixels = new int[BakedBlock.TILE * BakedBlock.TILE];
        Arrays.fill(pixels, 0x00606060);
        BakedBlock.Face lid = new BakedBlock.Face(pixels, 0, BlockFaces.LAYER_OPAQUE, 0, true, 0);
        BakedBlock.Face[] lids = new BakedBlock.Face[BlockFaces.COUNT];
        Arrays.fill(lids, lid);
        publish(0, new BakedBlock(lids, false, false, 0, false, false));
    }

    BakedBlock get(int model) {
        BakedBlock[] all = blocks;
        BakedBlock block = model < all.length ? all[model] : null;
        return block != null ? block : bake(model);
    }

    /** @return the pictures of a face of a block that {@link #get} returned before */
    PackFace packFace(int model, int face) {
        return packFaces[model * BlockFaces.COUNT + face];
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
        if (packFaces != null) {
            PackFace[] faces = packFaces;
            int needed = (model + 1) * BlockFaces.COUNT;
            faces = Arrays.copyOf(faces, needed > faces.length ? Math.max(needed, faces.length * 2) : faces.length);
            for (int face = 0; face < BlockFaces.COUNT; face++) {
                BakedBlock.Face look = block.faces()[face];
                if (look != null) {
                    boolean mixed = isPartlyTinted(look);
                    int[] plain = new int[BakedBlock.TILE * BakedBlock.TILE];
                    Arrays.fill(plain, mixed ? -1 : TileAtlas.average(look.pixels(), look.layer()));
                    faces[model * BlockFaces.COUNT + face] = new PackFace(tile(look.pixels(), look.layer()),
                            mixed ? tile(look.pixels(), LAYER_OVERLAY) : -1, tile(plain, look.layer()), mixed ? TileAtlas.Mix.of(look.pixels()) : null);
                }
            }
            packFaces = faces;
        }
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            BakedBlock.Face look = block.faces()[face];
            if (look != null) {
                newFaces.add(new FaceEntry(model * BlockFaces.COUNT + face, tile(look.pixels(), look.layer())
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

    private static boolean isPartlyTinted(BakedBlock.Face face) {
        if (face.tint() == 0 || face.layer() != BlockFaces.LAYER_OPAQUE) {
            return false;
        }
        for (int pixel : face.pixels()) {
            if (pixel >>> 24 < 128) {
                return true;
            }
        }
        return false;
    }

    private int tile(int[] pixels, int layer) {
        Picture picture = new Picture(pixels, layer);
        Integer known = tileIds.get(picture);
        if (known != null) {
            return known;
        }
        int id = tileIds.size();
        if (id >= maxTiles) {
            return 0;
        }
        tileIds.put(picture, id);
        newTiles.add(new Tile(id, pixels, layer));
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
