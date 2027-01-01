package com.ashfall.terrain.block;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A tuft of living coral. It grows out of any side of a solid block, so a rock can be covered with it like a shrub, and out of the branches of the coral trees,
 * where it takes the place of leaves. Lives only in water and comes off with whatever it sits on.
 */
public class CoralPolypsBlock extends Block implements LiquidBlockContainer {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    /** for the flat kinds: which of the two upright planes a tuft that points up or down lies in */
    public static final BooleanProperty TURNED = BooleanProperty.create("turned");

    private static final VoxelShape[] SHAPES = new VoxelShape[6];

    static {
        for (Direction d : Direction.values()) {
            double x0 = d == Direction.WEST ? 4 : d == Direction.EAST ? 0 : 2, x1 = d == Direction.WEST ? 16 : d == Direction.EAST ? 12 : 14;
            double y0 = d == Direction.DOWN ? 4 : d == Direction.UP ? 0 : 2, y1 = d == Direction.DOWN ? 16 : d == Direction.UP ? 12 : 14;
            double z0 = d == Direction.NORTH ? 4 : d == Direction.SOUTH ? 0 : 2, z1 = d == Direction.NORTH ? 16 : d == Direction.SOUTH ? 12 : 14;
            SHAPES[d.ordinal()] = Block.box(x0, y0, z0, x1, y1, z1);
        }
    }

    public CoralPolypsBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(TURNED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TURNED);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).ordinal()];
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos base = pos.relative(facing.getOpposite());
        BlockState holder = level.getBlockState(base);
        return holder.getBlock() instanceof CoralHolder || holder.isFaceSturdy(level, base, facing);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        if (!fluid.is(Fluids.WATER) || !fluid.isSource()) return null;
        BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace()).setValue(TURNED, context.getHorizontalDirection().getAxis() == Direction.Axis.X);
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (dir == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return state;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource();
    }

    @Override
    public boolean canPlaceLiquid(LivingEntity user, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState turned = state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90 ? turned.cycle(TURNED) : turned;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }
}
