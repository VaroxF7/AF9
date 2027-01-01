package com.tterrag.registrate.client;

import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.stream.IntStream;

/** Presents one tint index of a {@link BlockColor} to the game. */
public record BlockColorTintSource(BlockColor handler, int tintIndex) implements BlockTintSource {

    /** The highest number of tint indices a block model may use with a {@link BlockColor}. */
    public static final int MAX_TINT_INDICES = 16;

    public static List<BlockTintSource> all(BlockColor handler) {
        return IntStream.range(0, MAX_TINT_INDICES)
                .<BlockTintSource>mapToObj(i -> new BlockColorTintSource(handler, i)).toList();
    }

    @Override
    public int color(BlockState state) {
        return handler.getColor(state, null, null, tintIndex);
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        return handler.getColor(state, level, pos, tintIndex);
    }
}
