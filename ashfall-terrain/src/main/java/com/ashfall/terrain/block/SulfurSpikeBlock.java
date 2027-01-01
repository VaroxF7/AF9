package com.ashfall.terrain.block;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;

/** The formation of sulfur: unlike other stone it grows while one watches, downwards from a sulfur roof, until it is three blocks long. */
public class SulfurSpikeBlock extends CaveFormationBlock {
    private static final int LONGEST = 3;
    /** one random tick in this many makes a spike longer: every few hours */
    private static final int RARITY = 88;

    private final Predicate<BlockState> sulfur;

    /** @param sulfur the rock it grows from */
    public SulfurSpikeBlock(Properties properties, Predicate<BlockState> sulfur) {
        super(properties);
        this.sulfur = sulfur;
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return state.getValue(TIP_DIRECTION) == Direction.DOWN && state.getValue(THICKNESS) == SpeleothemThickness.TIP;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(RARITY) != 0 || !level.getBlockState(pos.below()).isAir()) return;
        BlockPos.MutableBlockPos up = pos.mutable();
        int length = 1;
        while (isFormation(level.getBlockState(up.move(Direction.UP)), Direction.DOWN)) length++;
        if (length >= LONGEST || !this.sulfur.test(level.getBlockState(up))) return;
        level.setBlockAndUpdate(pos.below(), defaultBlockState().setValue(TIP_DIRECTION, Direction.DOWN)); // the pieces above grow thicker by themselves
    }
}
