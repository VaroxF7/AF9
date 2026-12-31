package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A curtain of thin icicles that hangs from a ceiling, up to {@link #MAX_LENGTH} blocks long. Each block shows its part of one long picture
 * ({@link Part}, worked out from the blocks above and below), so a curtain tapers from its ragged top to the tips whatever its length. It falls when the
 * block it hangs from goes.
 */
public class HangingIceBlock extends Block {
    public static final int MAX_LENGTH = 4;
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    private static final VoxelShape WHOLE = Block.box(1.0D, 0.0D, 1.0D, 15.0D, 16.0D, 15.0D);
    private static final VoxelShape TIPS = Block.box(2.0D, 3.0D, 2.0D, 14.0D, 16.0D, 14.0D);

    /** Which block of a curtain this is; curtains of one, two and three or more blocks have pictures of their own. */
    public enum Part implements StringRepresentable {
        SINGLE("single"), TOP_OF_TWO("top_of_two"), TIPS_OF_TWO("tips_of_two"), TOP("top"), MIDDLE("middle"), TIPS("tips");

        private final String id;

        Part(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }

        /** The part of block {@code index} (0 is the one at the ceiling) of a curtain {@code length} blocks long. */
        public static Part of(int index, int length) {
            if (length <= 1) return SINGLE;
            if (length == 2) return index == 0 ? TOP_OF_TWO : TIPS_OF_TWO;
            return index == 0 ? TOP : index >= length - 1 ? TIPS : MIDDLE;
        }
    }

    public HangingIceBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, Part.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    private int count(BlockGetter level, BlockPos pos, Direction way) {
        int n = 0;
        BlockPos.MutableBlockPos p = pos.mutable();
        while (n < MAX_LENGTH && level.getBlockState(p.move(way)).is(this)) n++;
        return n;
    }

    private BlockState fitted(BlockGetter level, BlockPos pos) {
        int above = count(level, pos, Direction.UP);
        return defaultBlockState().setValue(PART, Part.of(above, above + 1 + count(level, pos, Direction.DOWN)));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = fitted(context.getLevel(), context.getClickedPos());
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos above = pos.above();
        BlockState holder = level.getBlockState(above);
        if (holder.is(this)) return count(level, pos, Direction.UP) < MAX_LENGTH;
        return holder.isFaceSturdy(level, above, Direction.DOWN);
    }

    @Override
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction from, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (from.getAxis() != Direction.Axis.Y) return state;
        return canSurvive(state, level, pos) ? fitted(level, pos) : Blocks.AIR.defaultBlockState();
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(PART)) {
            case SINGLE, TIPS_OF_TWO, TIPS -> TIPS;
            default -> WHOLE;
        };
    }
}
