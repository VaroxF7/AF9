package com.ashfall.lod.render;

/**
 * How one block state looks to the LOD: up to six faces with a 16x16 picture each.
 *
 * @param faces      by {@link BlockFaces} number, {@code null} where the block shows nothing
 * @param occludes   a full opaque cube that hides its neighbours' faces
 * @param mergesSelf faces between two of these blocks are not drawn (glass, leaves, fluids)
 * @param fluid      equal, non-zero numbers mean the same fluid
 * @param darkens    darkens the corners of the faces around it, as full blocks do with smooth lighting
 * @param darkened   whether its own faces get darker next to such blocks
 * @param joins      reaches out to some of its neighbours, as the branches of Dynamic Trees do, see {@link BlockTable#joined}
 * @param wide       reaches into the blocks beside it, as thick trunks do, see {@link BlockTable#beside}
 */
record BakedBlock(Face[] faces, boolean occludes, boolean mergesSelf, int fluid, boolean darkens, boolean darkened, boolean joins, boolean wide) {

    static final int TILE = 16;
    static final BakedBlock NOTHING = new BakedBlock(new Face[BlockFaces.COUNT], false, false, 0, false, false, false, false);

    /**
     * @param pixels   256 ARGB values, index {@code b * 16 + a}. On opaque faces alpha is the share of the biome tint
     * @param inset    distance from the side of the block, in 1/64 block
     * @param layer    one of the {@link BlockFaces} layers
     * @param tint     1-based number of the biome colour, 0 for none
     * @param shaded   whether the face gets the usual darkening by direction
     * @param emission light the face gives itself, 0..15
     */
    record Face(int[] pixels, int inset, int layer, int tint, boolean shaded, int emission) {}
}
