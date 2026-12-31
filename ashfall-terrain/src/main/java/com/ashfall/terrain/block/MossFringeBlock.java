package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The torn edge of a moss floor on the rock beside it, so moss and rock do not meet in a straight line (the ice caves' {@link IceEdgedBlock} does the same with
 * ice). It lies flat in the air over the rock, so it works on every rock. One property per side with moss; it goes when the last of them or the rock below goes.
 */
public class MossFringeBlock extends Block {
    public static final Map<Direction, BooleanProperty> SIDES = PipeBlock.PROPERTY_BY_DIRECTION;
    private static final VoxelShape FLAT = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 0.5D, 16.0D);

    private final Predicate<BlockState> moss;

    /** @param moss the full blocks whose moss reaches over the rock beside them */
    public MossFringeBlock(Properties properties, Predicate<BlockState> moss) {
        super(properties);
        this.moss = moss;
        BlockState none = stateDefinition.any();
        for (Direction d : Direction.Plane.HORIZONTAL) none = none.setValue(SIDES.get(d), Boolean.FALSE);
        registerDefaultState(none);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST);
    }

    /** The fringe for the cell {@code pos} over a floor, or null when no moss lies beside that floor. */
    public BlockState fringeAt(BlockGetter level, BlockPos pos) {
        BlockState state = defaultBlockState();
        BlockPos floor = pos.below();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (this.moss.test(level.getBlockState(floor.relative(d)))) state = state.setValue(SIDES.get(d), Boolean.TRUE);
        }
        return state == defaultBlockState() ? null : state;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return !this.moss.test(below) && below.isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** The moss lies one block lower than the fringe, so only its own sides and the block below tell it of a change; both make it look again. */
    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction from, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        BlockState now = canSurvive(state, level, pos) ? fringeAt(level, pos) : null;
        return now == null ? Blocks.AIR.defaultBlockState() : now;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FLAT;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState out = state;
        for (Direction d : Direction.Plane.HORIZONTAL) out = out.setValue(SIDES.get(rotation.rotate(d)), state.getValue(SIDES.get(d)));
        return out;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState out = state;
        for (Direction d : Direction.Plane.HORIZONTAL) out = out.setValue(SIDES.get(mirror.mirror(d)), state.getValue(SIDES.get(d)));
        return out;
    }
}
