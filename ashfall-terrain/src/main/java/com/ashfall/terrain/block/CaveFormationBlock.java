package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A stalactite or stalagmite of one cave stone (Terra's own block, written for the cave formations of {@code TerraCaveFormations}).
 * {@code vertical_direction} is the way the tip points: DOWN hangs from the ceiling (stalactite), UP stands on the floor (stalagmite). The
 * thickness runs from a thin tip to a broad base; where a stalactite and a stalagmite meet, both ends are {@code tip_merge} and read as one column.
 * The thickness follows the neighbouring formation blocks, so it stays right when a player breaks a piece or builds one. Needs a solid
 * face (or a formation of the same direction) on the side it is attached to; it breaks off when that goes away.
 */
public class CaveFormationBlock extends Block implements SimpleWaterloggedBlock {
    public static final DirectionProperty TIP_DIRECTION = BlockStateProperties.VERTICAL_DIRECTION;
    public static final EnumProperty<DripstoneThickness> THICKNESS = BlockStateProperties.DRIPSTONE_THICKNESS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    // TFC's RockSpikeBlock shapes (EUPL-1.2): tip 4 px, middle 8 px, base 12 px wide, all full height; frustum and middle share the middle prism
    private static final VoxelShape TIP_MERGE = Block.box(6.0D, 0.0D, 6.0D, 10.0D, 16.0D, 10.0D);
    private static final VoxelShape UP_TIP = TIP_MERGE;
    private static final VoxelShape DOWN_TIP = TIP_MERGE;
    private static final VoxelShape FRUSTUM = Block.box(4.0D, 0.0D, 4.0D, 12.0D, 16.0D, 12.0D);
    private static final VoxelShape MIDDLE = FRUSTUM;
    private static final VoxelShape BASE = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 16.0D, 14.0D);

    public CaveFormationBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TIP_DIRECTION, Direction.UP)
                .setValue(THICKNESS, DripstoneThickness.TIP).setValue(WATERLOGGED, Boolean.FALSE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TIP_DIRECTION, THICKNESS, WATERLOGGED);
    }

    /** True when the formation at {@code pos} with the given tip direction has something to grow from. */
    private static boolean canStay(LevelReader level, BlockPos pos, Direction tip) {
        BlockPos base = pos.relative(tip.getOpposite());
        BlockState at = level.getBlockState(base);
        return at.isFaceSturdy(level, base, tip) || isFormation(at, tip);
    }

    public static boolean isFormation(BlockState state, Direction tip) {
        return state.getBlock() instanceof CaveFormationBlock && state.getValue(TIP_DIRECTION) == tip;
    }

    /** The thickness a formation at {@code pos} should have, from its neighbours (a thin tip at the free end, a broad base at the support). */
    public static DripstoneThickness thicknessAt(LevelReader level, BlockPos pos, Direction tip, boolean mergeTips) {
        BlockState ahead = level.getBlockState(pos.relative(tip));
        if (isFormation(ahead, tip.getOpposite())) {
            return mergeTips || ahead.getValue(THICKNESS) == DripstoneThickness.TIP_MERGE ? DripstoneThickness.TIP_MERGE : DripstoneThickness.TIP;
        }
        if (!isFormation(ahead, tip)) return DripstoneThickness.TIP;
        DripstoneThickness next = ahead.getValue(THICKNESS);
        if (next == DripstoneThickness.TIP || next == DripstoneThickness.TIP_MERGE) return DripstoneThickness.FRUSTUM;
        BlockState behind = level.getBlockState(pos.relative(tip.getOpposite()));
        return isFormation(behind, tip) ? DripstoneThickness.MIDDLE : DripstoneThickness.BASE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction tip = context.getNearestLookingVerticalDirection().getOpposite();
        Direction use = canStay(level, pos, tip) ? tip : (canStay(level, pos, tip.getOpposite()) ? tip.getOpposite() : null);
        if (use == null) return null;
        FluidState fluid = level.getFluidState(pos);
        return defaultBlockState().setValue(TIP_DIRECTION, use).setValue(THICKNESS, thicknessAt(level, pos, use, !context.isSecondaryUseActive()))
                .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canStay(level, pos, state.getValue(TIP_DIRECTION));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction from, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        Direction tip = state.getValue(TIP_DIRECTION);
        if (from.getAxis() != Direction.Axis.Y) return state;
        if (from == tip.getOpposite() && !canSurvive(state, level, pos)) {
            level.scheduleTick(pos, this, 1); // the support is gone: break off next tick
            return state;
        }
        boolean merge = state.getValue(THICKNESS) == DripstoneThickness.TIP_MERGE;
        DripstoneThickness t = thicknessAt(level, pos, tip, merge);
        return t == state.getValue(THICKNESS) ? state : state.setValue(THICKNESS, t);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!canSurvive(state, level, pos)) level.destroyBlock(pos, true);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        DripstoneThickness t = state.getValue(THICKNESS);
        VoxelShape shape;
        switch (t) {
            case TIP_MERGE: shape = TIP_MERGE; break;
            case TIP: shape = state.getValue(TIP_DIRECTION) == Direction.DOWN ? DOWN_TIP : UP_TIP; break;
            case FRUSTUM: shape = FRUSTUM; break;
            case MIDDLE: shape = MIDDLE; break;
            default: shape = BASE; break;
        }
        Vec3 offset = state.getOffset(level, pos);
        return shape.move(offset.x, 0.0D, offset.z);
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return false;
    }

    @Override
    public float getMaxHorizontalOffset() {
        return 0.125F;
    }
}
