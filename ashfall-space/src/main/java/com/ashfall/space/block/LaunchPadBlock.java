package com.ashfall.space.block;

import org.jspecify.annotations.Nullable;


import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One item places the whole pad of three by three blocks; the clicked block is its middle. {@code x} and {@code z} say which ninth a block is. */
public class LaunchPadBlock extends Block {
    public static final IntegerProperty X = IntegerProperty.create("x", 0, 2);
    public static final IntegerProperty Z = IntegerProperty.create("z", 0, 2);
    /** In sixteenths of a block. */
    public static final int HEIGHT = 6;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, HEIGHT, 16);

    public LaunchPadBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(X, 1).setValue(Z, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(X, Z);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    public static BlockPos middle(BlockPos pos, BlockState state) {
        return pos.offset(1 - state.getValue(X), 0, 1 - state.getValue(Z));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        for (BlockPos pos : BlockPos.betweenClosed(context.getClickedPos().offset(-1, 0, -1), context.getClickedPos().offset(1, 0, 1))) {
            if (!context.getLevel().getBlockState(pos).canBeReplaced() || !context.getLevel().getWorldBorder().isWithinBounds(pos)) {
                return null;
            }
        }
        return this.defaultBlockState();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        if (level.isClientSide()) {
            return;
        }
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                if (x != 1 || z != 1) {     // without neighbour updates until all nine stand, or the first ones would take themselves for broken
                    level.setBlock(pos.offset(x - 1, 0, z - 1), state.setValue(X, x).setValue(Z, z), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction to, BlockPos neighbourPos,
            BlockState neighbour, RandomSource random) {
        int x = state.getValue(X) + to.getStepX();
        int z = state.getValue(Z) + to.getStepZ();
        if (to.getAxis().isHorizontal() && x >= 0 && x <= 2 && z >= 0 && z <= 2
                && !(neighbour.is(this) && neighbour.getValue(X) == x && neighbour.getValue(Z) == z)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, level, ticks, pos, to, neighbourPos, neighbour, random);
    }

    /** The item drops from the middle block only (loot table), so in creative the middle goes first and without a drop. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && (player.preventsBlockDrops() || !player.hasCorrectToolForDrops(state, level, pos))) {
            BlockPos middle = middle(pos, state);
            BlockState there = level.getBlockState(middle);
            if (!middle.equals(pos) && there.is(this)) {
                level.setBlock(middle, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
