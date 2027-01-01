package com.ashfall.lod.render;

import net.minecraft.core.Direction;

/**
 * Face numbering of LOD quads and the two axes a face is spread over.
 *
 * <p>Every face is described in the same way: {@code a} and {@code b} are the world axes along the face, both growing
 * with the world coordinate, so a texel of a face always belongs to the same spot of the block.
 */
final class BlockFaces {

    static final int UP = 0;
    static final int DOWN = 1;
    static final int SOUTH = 2;
    static final int NORTH = 3;
    static final int EAST = 4;
    static final int WEST = 5;
    static final int COUNT = 6;

    static final int LAYER_OPAQUE = 0;
    static final int LAYER_CUTOUT = 1;
    static final int LAYER_TRANSLUCENT = 2;

    private static final int X = 0;
    private static final int Y = 1;
    private static final int Z = 2;

    private static final Direction[] DIRECTIONS = {Direction.UP, Direction.DOWN, Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST};

    private BlockFaces() {}

    static Direction direction(int face) {
        return DIRECTIONS[face];
    }

    static int axisNormal(int face) {
        return face <= DOWN ? Y : face <= NORTH ? Z : X;
    }

    static int axisA(int face) {
        return face >= EAST ? Z : X;
    }

    static int axisB(int face) {
        return face <= DOWN ? Z : Y;
    }

    /** @return whether the face looks along the positive direction of its axis */
    static boolean positive(int face) {
        return (face & 1) == 0;
    }
}
