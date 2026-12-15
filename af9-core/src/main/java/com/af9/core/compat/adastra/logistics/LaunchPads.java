package com.af9.core.compat.adastra.logistics;

import earth.terrarium.adastra.common.blocks.LaunchPadBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import org.jetbrains.annotations.Nullable;

/** Ad Astra's launch pads (the landing pads of the cargo rockets): finding the pad a block touches, and what stands on it. */
public final class LaunchPads {

    private LaunchPads() {}

    public static boolean isPad(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof LaunchPadBlock;
    }

    /**
     * The centre block of the launch pad that the block at {@code pos} touches (sharing a face with any of the pad's nine
     * blocks), or null.
     */
    @Nullable
    public static BlockPos padNextTo(Level level, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            BlockPos neighbour = pos.relative(direction);
            BlockState state = level.getBlockState(neighbour);
            if (state.getBlock() instanceof LaunchPadBlock pad && state.hasProperty(LaunchPadBlock.PART)) {
                return pad.getController(state, neighbour);
            }
        }
        return null;
    }

    /** What stands on the pad: the box over its three by three blocks, as high as the biggest rocket. */
    public static AABB above(BlockPos centre) {
        return new AABB(centre).inflate(1.0, 0.0, 1.0).expandTowards(0.0, 22.0, 0.0);
    }

    /** Whether the player may use a loader at this position (the usual 8 block reach of a container screen). */
    public static boolean near(Player player, BlockPos pos) {
        return player.distanceToSqr(pos.getCenter()) <= 64;
    }
}
