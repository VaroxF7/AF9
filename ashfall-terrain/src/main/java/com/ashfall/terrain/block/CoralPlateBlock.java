package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The thin plate of a table coral. Plates join into one disc with a rounded rim; each is held by the branch or block under it, or by the plate beside it. */
public class CoralPlateBlock extends Block implements SimpleWaterloggedBlock {

    /** the side this plate is held from: down, or the next plate towards the stem */
    public static final EnumProperty<Direction> HELD = EnumProperty.create("held", Direction.class, d -> d != Direction.UP);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final Map<Direction, BooleanProperty> JOINED = new EnumMap<>(Map.of(Direction.NORTH, PipeBlock.NORTH, Direction.EAST, PipeBlock.EAST,
            Direction.SOUTH, PipeBlock.SOUTH, Direction.WEST, PipeBlock.WEST));

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 3, 16);

    public CoralPlateBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(HELD, Direction.DOWN).setValue(WATERLOGGED, false);
        for (BooleanProperty side : JOINED.values()) state = state.setValue(side, false);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HELD, WATERLOGGED, PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction held = state.getValue(HELD);
        BlockPos base = pos.relative(held);
        BlockState holder = level.getBlockState(base);
        if (held != Direction.DOWN) return holder.is(this) && holder.getValue(HELD) != held.getOpposite();
        return holder.getBlock() instanceof CoralHolder || holder.isFaceSturdy(level, base, Direction.UP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelAccessor level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState().setValue(WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
        for (Direction d : Direction.Plane.HORIZONTAL) state = state.setValue(JOINED.get(d), level.getBlockState(pos.relative(d)).is(this));
        if (state.canSurvive(level, pos)) return state;
        for (Direction d : context.getNearestLookingDirections()) {
            if (d.getAxis().isHorizontal() && state.setValue(HELD, d).canSurvive(level, pos)) return state.setValue(HELD, d);
        }
        return null;
    }

    @Override
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (dir == state.getValue(HELD) && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return dir.getAxis().isHorizontal() ? state.setValue(JOINED.get(dir), neighbor.is(this)) : state;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource() : super.getFluidState(state);
    }
}
