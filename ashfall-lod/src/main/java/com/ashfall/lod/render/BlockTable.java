package com.ashfall.lod.render;

import com.ashfall.lod.world.LodPalette;
import com.ashfall.lod.world.LodVoxel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Looks of all block states used so far, baked the first time a mesh needs them.
 *
 * <p>The mesh threads read it without locks. The render thread picks up new pictures and face entries with
 * {@link #takeNewTiles} and {@link #takeNewFaces}.
 */
final class BlockTable {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/blocks");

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

    /** A block as it looks next to certain neighbours. */
    private record Variant(int model, BakedBlock block, PackFace[] packFaces) {}

    /** What a block that reaches out to its neighbours has on one side. */
    private static final int NOT_JOINED = 0;
    /** A part as thick as the block itself. */
    private static final int JOINED = 1;
    /** A much thinner part. */
    private static final int THINLY_JOINED = 2;
    /** From this share of the own thickness on a part counts as just as thick. Each difference that counts multiplies the pictures. */
    private static final float SAME_THICKNESS = 0.5f;
    /** Half the width, in blocks, from which on thin side branches are left out: they would be three pixels long or less. */
    private static final float THICK = 4.5f / 16;

    /** Average colours of variants are rounded, so that the many looks of a branch share a few pictures. */
    private static final int VARIANT_SHADES = 0xF0F8F8F8;

    /** By model id - {@link LodVoxel#MAX_MODELS}. */
    private final AtomicReferenceArray<Variant> variants = new AtomicReferenceArray<>(LodVoxel.VARIANTS);
    private int variantCount;
    /** Model ids of the variants by block and neighbours. */
    private final Map<Long, Integer> variantIds = new ConcurrentHashMap<>();
    /** By block, side and neighbour: one of the three constants above. */
    private final Map<Long, Integer> joints = new ConcurrentHashMap<>();
    private boolean fullReported;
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
        publish(0, new BakedBlock(lids, false, false, 0, false, false, false, false));
    }

    BakedBlock get(int model) {
        if (model >= LodVoxel.MAX_MODELS) {
            return variants.get(model - LodVoxel.MAX_MODELS).block();
        }
        BakedBlock[] all = blocks;
        BakedBlock block = model < all.length ? all[model] : null;
        return block != null ? block : bake(model);
    }

    /** @return the pictures of a face of a block that {@link #get} returned before */
    PackFace packFace(int model, int face) {
        return model >= LodVoxel.MAX_MODELS ? variants.get(model - LodVoxel.MAX_MODELS).packFaces()[face] : packFaces[model * BlockFaces.COUNT + face];
    }

    /** @return the block itself for the numbers that {@link #joined} and {@link #beside} give */
    int base(int model) {
        return model >= LodVoxel.MAX_MODELS ? variants.get(model - LodVoxel.MAX_MODELS).model() : model;
    }

    BlockState state(int model) {
        return palette.state(base(model));
    }

    /**
     * The look of a block that {@link BakedBlock#joins reaches out} to its neighbours. Such a model is made for the block and
     * what is around it, so the block alone is only a knot without the parts that connect it.
     *
     * @param around by {@link BlockFaces} number: the blocks around it, 0 for air
     * @param coarse for voxels that stand for several blocks: only tells apart along which axes the block goes on
     * @return the number of a block that looks like that
     */
    int joined(int model, int[] around, boolean coarse) {
        long key = 0;
        for (int face = BlockFaces.COUNT - 1; face >= 0; face--) {
            key = key << 2 | (around[face] == 0 ? NOT_JOINED : joint(model, face, around[face]));
        }
        if (key == 0) {
            return model;
        }
        if (coarse) {
            long axes = 0;
            for (int face = 0; face < BlockFaces.COUNT; face += 2) {
                axes |= (key >> face * 2 & 0xF) != 0 ? (JOINED | JOINED << 2) << face * 2 : 0;
            }
            key = axes;
        }
        key |= (long) model << 16;
        Integer known = variantIds.get(key);
        return known != null ? known : bakeJoined(model, key);
    }

    private int joint(int model, int face, int neighbour) {
        long key = (long) model << 32 | (long) neighbour << 3 | face;
        Integer known = joints.get(key);
        if (known == null) {
            known = findJoint(palette.state(model), face, palette.state(neighbour));
            joints.put(key, known);
        }
        return known;
    }

    private int findJoint(BlockState state, int face, BlockState neighbour) {
        float whole = baker.reach(state, face, state);
        if (whole == 0 || baker.reach(state, face, null) > 0) {
            return NOT_JOINED;
        }
        float reach = baker.reach(state, face, neighbour);
        if (reach == 0) {
            return NOT_JOINED;
        }
        if (reach >= whole * SAME_THICKNESS || whole - reach < 1.5f / 16 || thinner(state) == state) {
            return JOINED;
        }
        // A trunk without any gap is worth a picture, whatever it ends in.
        return whole < THICK || face <= BlockFaces.DOWN ? THINLY_JOINED : NOT_JOINED;
    }

    /** @return the same block with half its {@code radius}, or the block itself if it has none */
    private static BlockState thinner(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty radius && radius.getName().equals("radius")) {
                int half = state.getValue(radius) / 2;
                return radius.getPossibleValues().contains(half) ? state.setValue(radius, half) : state;
            }
        }
        return state;
    }

    private synchronized int bakeJoined(int model, long key) {
        Integer known = variantIds.get(key);
        if (known != null) {
            return known;
        }
        BlockState state = palette.state(model);
        BlockState[] around = new BlockState[BlockFaces.COUNT];
        boolean[] closed = new boolean[BlockFaces.COUNT];
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            int joint = (int) (key >> face * 2) & 3;
            around[face] = joint == JOINED ? state : joint == THINLY_JOINED ? thinner(state) : null;
            closed[face] = joint == JOINED;
        }
        BakedBlock block = baker.bakeJoined(state, around, closed);
        int id = block != null ? addVariant(model, block, model) : model;
        variantIds.put(key, id);
        return id;
    }

    /**
     * The part of a {@link BakedBlock#wide} block that reaches into a block beside it.
     *
     * @param x how far that block is away, -1..1, the same for {@code z}
     * @return the number of a block that looks like that, 0 if nothing of it is there
     */
    int beside(int model, int x, int z) {
        long key = (long) model << 16 | 1 << 15 | (x + 1) << 2 | z + 1;
        Integer known = variantIds.get(key);
        return known != null ? known : bakeBeside(model, x, z, key);
    }

    private synchronized int bakeBeside(int model, int x, int z, long key) {
        Integer known = variantIds.get(key);
        if (known != null) {
            return known;
        }
        BakedBlock block = baker.bakeBeside(palette.state(model), x, z);
        boolean anything = false;
        for (BakedBlock.Face face : block.faces()) {
            anything |= face != null;
        }
        int id = anything ? addVariant(model, block, 0) : 0;
        variantIds.put(key, id);
        return id;
    }

    private int addVariant(int model, BakedBlock block, int whenFull) {
        // Blocks that have not been seen yet need the rest of the pictures more.
        if (variantCount == LodVoxel.VARIANTS || tileIds.size() > maxTiles / 4 * 3) {
            if (!fullReported) {
                fullReported = true;
                LOGGER.warn("{} different looks of connected blocks, further ones are drawn unconnected in the LOD", variantCount);
            }
            return whenFull;
        }
        int id = LodVoxel.MAX_MODELS + variantCount;
        PackFace[] pictures = packFaces != null ? pictures(block, VARIANT_SHADES) : null;
        addFaces(id, block);
        variants.set(variantCount++, new Variant(model, block, pictures));
        return id;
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
            System.arraycopy(pictures(block, -1), 0, faces, model * BlockFaces.COUNT, BlockFaces.COUNT);
            packFaces = faces;
        }
        addFaces(model, block);
        BakedBlock[] all = blocks;
        if (model >= all.length) {
            all = Arrays.copyOf(all, Math.max(model + 1, all.length * 2));
        } else {
            all = all.clone();
        }
        all[model] = block;
        blocks = all;
    }

    /** @param shades the bits of the average colours that count */
    private PackFace[] pictures(BakedBlock block, int shades) {
        PackFace[] out = new PackFace[BlockFaces.COUNT];
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            BakedBlock.Face look = block.faces()[face];
            if (look != null) {
                boolean mixed = isPartlyTinted(look);
                int[] plain = new int[BakedBlock.TILE * BakedBlock.TILE];
                Arrays.fill(plain, mixed ? -1 : TileAtlas.average(look.pixels(), look.layer()) & shades);
                out[face] = new PackFace(tile(look.pixels(), look.layer()),
                        mixed ? tile(look.pixels(), LAYER_OVERLAY) : -1, tile(plain, look.layer()), mixed ? TileAtlas.Mix.of(look.pixels()) : null);
            }
        }
        return out;
    }

    private void addFaces(int model, BakedBlock block) {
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
