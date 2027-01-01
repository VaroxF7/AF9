package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A plant two blocks wide, two deep and one or two high. Every block of it knows its place in the plant ({@link #EAST}, {@link #SOUTH}, {@link #HALF}); the block in the
 * north-west corner of the lower layer ({@link #isRoot}) draws the whole plant and drops it. All of them stand or fall together: each looks at the blocks of the plant beside
 * it, so one that goes takes the rest with it.
 */
public class WidePlantBlock extends Block {
    public static final BooleanProperty EAST = BooleanProperty.create("east"), SOUTH = BooleanProperty.create("south");
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    private static final VoxelShape FULL = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D), LOW = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 11.0D, 16.0D);

    private final int height;
    private final Predicate<BlockState> ground;

    /**
     * @param height 1 or 2 blocks
     * @param ground what it stands on, beside every sturdy top face of rock
     */
    public WidePlantBlock(Properties properties, int height, Predicate<BlockState> ground) {
        super(properties);
        this.height = height;
        this.ground = ground;
        registerDefaultState(stateDefinition.any().setValue(EAST, Boolean.FALSE).setValue(SOUTH, Boolean.FALSE).setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(EAST, SOUTH, HALF);
    }

    public int height() {
        return this.height;
    }

    /** The block of the plant that lies this far from its root block. */
    public BlockState part(int east, int up, int south) {
        return defaultBlockState().setValue(EAST, east > 0).setValue(SOUTH, south > 0).setValue(HALF, up > 0 ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
    }

    public static boolean isRoot(BlockState state) {
        return !state.getValue(EAST) && !state.getValue(SOUTH) && state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    private static BlockPos root(BlockState state, BlockPos pos) {
        return pos.offset(state.getValue(EAST) ? -1 : 0, state.getValue(HALF) == DoubleBlockHalf.UPPER ? -1 : 0, state.getValue(SOUTH) ? -1 : 0);
    }

    private boolean stands(LevelReader level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return this.ground.test(below) || below.isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Whether the whole plant has room and ground when its root block is put at {@code root}. */
    public boolean fits(LevelReader level, BlockPos root, Predicate<BlockState> free) {
        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                if (!stands(level, root.offset(x, 0, z))) return false;
                for (int y = 0; y < this.height; y++) {
                    if (!free.test(level.getBlockState(root.offset(x, y, z)))) return false;
                }
            }
        }
        return true;
    }

    /** Puts the whole plant into the world. */
    public void place(LevelAccessor level, BlockPos root, int flags) {
        for (int y = 0; y < this.height; y++) {
            for (int x = 0; x < 2; x++) {
                for (int z = 0; z < 2; z++) {
                    level.setBlock(root.offset(x, y, z), part(x, y, z), flags);
                }
            }
        }
    }

    /** The plant grows away from the player, so it never needs the room he stands in. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean east = context.getHorizontalDirection().getStepX() < 0 || context.getHorizontalDirection().getStepX() == 0 && context.getClickLocation().x - context.getClickedPos().getX() < 0.5;
        boolean south = context.getHorizontalDirection().getStepZ() < 0 || context.getHorizontalDirection().getStepZ() == 0 && context.getClickLocation().z - context.getClickedPos().getZ() < 0.5;
        BlockState state = part(east ? 1 : 0, 0, south ? 1 : 0);
        BlockPos root = root(state, context.getClickedPos());
        if (root.getY() + this.height - 1 > context.getLevel().getMaxY()) return null;
        return fits(context.getLevel(), root, BlockState::canBeReplaced) ? state : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        place(level, root(state, pos), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.updateNeighborsAt(pos, this);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER || stands(level, pos);
    }

    /** The state the neighbour in this direction has to have, or null when the plant does not reach there. */
    private BlockState wanted(BlockState state, Direction side) {
        boolean east = state.getValue(EAST), south = state.getValue(SOUTH), upper = state.getValue(HALF) == DoubleBlockHalf.UPPER;
        return switch (side) {
            case EAST -> east ? null : state.setValue(EAST, Boolean.TRUE);
            case WEST -> east ? state.setValue(EAST, Boolean.FALSE) : null;
            case SOUTH -> south ? null : state.setValue(SOUTH, Boolean.TRUE);
            case NORTH -> south ? state.setValue(SOUTH, Boolean.FALSE) : null;
            case UP -> upper || this.height < 2 ? null : state.setValue(HALF, DoubleBlockHalf.UPPER);
            case DOWN -> upper ? state.setValue(HALF, DoubleBlockHalf.LOWER) : null;
        };
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction from, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        BlockState wanted = wanted(state, from);
        if (wanted != null && neighbour != wanted || from == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return state;
    }

    /** In creative mode nothing drops: the root goes first, without a trace, whichever block was hit. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.isCreative() && !isRoot(state)) {
            BlockPos root = root(state, pos);
            BlockState there = level.getBlockState(root);
            if (there.is(this) && isRoot(there)) {
                level.setBlock(root, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, root, Block.getId(there));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return this.height == 1 || state.getValue(HALF) == DoubleBlockHalf.UPPER ? LOW : FULL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isPathfindable(BlockState state, PathComputationType type) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState out = state;
        for (int i = 0; i < rotation.ordinal(); i++) { // a quarter turn takes north-west to north-east to south-east to south-west
            out = out.setValue(EAST, !out.getValue(SOUTH)).setValue(SOUTH, out.getValue(EAST));
        }
        return out;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return switch (mirror) {
            case FRONT_BACK -> state.setValue(EAST, !state.getValue(EAST));
            case LEFT_RIGHT -> state.setValue(SOUTH, !state.getValue(SOUTH));
            default -> state;
        };
    }
}
