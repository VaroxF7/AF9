package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.LevelReader;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Rock or gravel of the ice caves: ice and rime lying beside it reach over its top with a torn edge ({@link IceEdge}), so the two do not meet in a
 * straight line. One property per side; the model adds one flat overlay for each.
 */
public class IceEdgedBlock extends Block {
    public static final EnumProperty<IceEdge> NORTH = EnumProperty.create("north", IceEdge.class);
    public static final EnumProperty<IceEdge> EAST = EnumProperty.create("east", IceEdge.class);
    public static final EnumProperty<IceEdge> SOUTH = EnumProperty.create("south", IceEdge.class);
    public static final EnumProperty<IceEdge> WEST = EnumProperty.create("west", IceEdge.class);
    private static final Map<Direction, EnumProperty<IceEdge>> SIDES = Map.of(Direction.NORTH, NORTH, Direction.EAST, EAST, Direction.SOUTH, SOUTH,
            Direction.WEST, WEST);

    private final Function<BlockState, IceEdge> edgeOf;

    /** @param edgeOf the edge a neighbour draws over this block */
    public IceEdgedBlock(Properties properties, Function<BlockState, IceEdge> edgeOf) {
        super(properties);
        this.edgeOf = edgeOf;
        registerDefaultState(stateDefinition.any().setValue(NORTH, IceEdge.NONE).setValue(EAST, IceEdge.NONE).setValue(SOUTH, IceEdge.NONE)
                .setValue(WEST, IceEdge.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST);
    }

    /** The state with the edges of its four neighbours. */
    public BlockState withEdges(BlockGetter level, BlockPos pos) {
        BlockState state = defaultBlockState();
        for (Direction d : Direction.Plane.HORIZONTAL) state = state.setValue(SIDES.get(d), edgeOf.apply(level.getBlockState(pos.relative(d))));
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withEdges(context.getLevel(), context.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction from, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        return from.getAxis().isHorizontal() ? state.setValue(SIDES.get(from), edgeOf.apply(neighbour)) : state;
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
