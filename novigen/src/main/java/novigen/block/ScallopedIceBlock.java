package novigen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Ice with the cups that wind and meltwater leave on the walls of a glacier cave. The pattern is two blocks wide and high, so the cups run over the
 * block edges: {@code part} says which quarter of the picture each face shows, from whether x, y and z are odd (bits 0, 1 and 2).
 */
public class ScallopedIceBlock extends Block {
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 7);

    public ScallopedIceBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    /** The state that continues the pattern at a position. */
    public BlockState at(int x, int y, int z) {
        return defaultBlockState().setValue(PART, (x & 1) | (y & 1) << 1 | (z & 1) << 2);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        return at(pos.getX(), pos.getY(), pos.getZ());
    }
}
