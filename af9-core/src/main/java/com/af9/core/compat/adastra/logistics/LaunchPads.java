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
                return centre(level, pad.getController(state, neighbour));
            }
        }
        return null;
    }

    private static boolean isCentre(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof LaunchPadBlock && state.hasProperty(LaunchPadBlock.PART)
                && state.getValue(LaunchPadBlock.PART) == earth.terrarium.adastra.common.blocks.properties.LaunchPadPartProperty.CENTER;
    }

    /** A big pad: nine launch pads in a three by three square (nine by nine blocks). {@code middle} is the middle pad's centre. */
    private static boolean isBigPad(Level level, BlockPos middle) {
        for (int dx = -3; dx <= 3; dx += 3) {
            for (int dz = -3; dz <= 3; dz += 3) {
                if (!isCentre(level, middle.offset(dx, 0, dz))) return false;
            }
        }
        return true;
    }

    /**
     * Where the rocket stands for a launch pad whose centre block is {@code controller}: the Cargo Rocket is four times the
     * size of Ad Astra's rockets, so it stands on the middle of a big pad (nine pads in a square) when the pad is part of
     * one, and on the pad itself otherwise.
     */
    public static BlockPos centre(Level level, BlockPos controller) {
        for (int ox = -3; ox <= 3; ox += 3) {
            for (int oz = -3; oz <= 3; oz += 3) {
                BlockPos candidate = controller.offset(ox, 0, oz);
                if (isBigPad(level, candidate)) return candidate;
            }
        }
        return controller;
    }

    /** The place a rocket stands for the pad block at {@code pos} (any of its nine blocks), or null when it is no pad. */
    @Nullable
    public static BlockPos standingPlace(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof LaunchPadBlock pad && state.hasProperty(LaunchPadBlock.PART)) {
            return centre(level, pad.getController(state, pos));
        }
        return null;
    }

    /** What stands on the pad: the box over the rocket's footprint (nine by nine, for a big pad), as high as the rocket. */
    public static AABB above(BlockPos centre) {
        return new AABB(centre).inflate(4.0, 0.0, 4.0).expandTowards(0.0, 4.8 * AdAstraLogistics.SCALE + 2, 0.0);
    }

    /** Whether the player may use a loader at this position (the usual 8 block reach of a container screen). */
    public static boolean near(Player player, BlockPos pos) {
        return player.distanceToSqr(pos.getCenter()) <= 64;
    }
}
