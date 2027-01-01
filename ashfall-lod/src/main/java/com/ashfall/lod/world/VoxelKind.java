package com.ashfall.lod.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * What a block means for the LOD: how it is merged into coarser voxels, and whether it hides what is behind it.
 */
public final class VoxelKind {

    /** Nothing to draw. */
    public static final byte AIR = 0;
    /** Plants, torches and other blocks without collision. Coarser levels only keep them where they are dense. */
    public static final byte DECORATION = 1;
    /** Drawn, but light and view pass: leaves, slabs, glass, fences, fluids. */
    public static final byte PARTIAL = 2;
    /** A full cube that hides everything behind it. */
    public static final byte OPAQUE = 3;

    private VoxelKind() {}

    /** The state the LOD draws for a block: plants inside water are drawn as the water around them. */
    public static BlockState drawn(BlockState state) {
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty() && !state.isAir() && (hasNoCollision(state) || state.getRenderShape() == RenderShape.INVISIBLE)) {
            return fluid.createLegacyBlock();
        }
        return state;
    }

    public static byte of(BlockState state) {
        if (state.isAir()) {
            return AIR;
        }
        if (!state.getFluidState().isEmpty() && hasNoCollision(state)) {
            return PARTIAL;
        }
        if (state.getRenderShape() == RenderShape.INVISIBLE) {
            return AIR;
        }
        if (state.isSolidRender()) {
            return OPAQUE;
        }
        return hasNoCollision(state) ? DECORATION : PARTIAL;
    }

    private static boolean hasNoCollision(BlockState state) {
        try {
            return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        } catch (RuntimeException e) {
            // A modded shape that needs a real level: treat it as something solid enough to keep.
            return false;
        }
    }
}
