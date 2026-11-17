package novigen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A layer of sand (1 to 8 eighths of a block), behaving like a snow layer: it can be walked over, stacked by hand and
 * replaced when building. Unlike snow it never melts. Generated on dunes and desert slopes by the same rule as Terralith's snow layers.
 */
public class SandLayerBlock extends SnowLayerBlock {

    public SandLayerBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // sand does not melt
    }
}
