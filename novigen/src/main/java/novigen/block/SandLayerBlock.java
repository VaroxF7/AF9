package novigen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;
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
    public boolean isRandomlyTicking(BlockState state) {
        return false; // never ticks, so nothing can melt it
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // sand does not melt
    }

    /** Pick block gives this block's own item, never a snow layer. */
    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
        return new ItemStack(this.asItem());
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(this.asItem());
    }

    /** Solid: the collision box is as tall as the layer looks (snow is one layer lower), so nobody sinks in. */
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Block.box(0.0, 0.0, 0.0, 16.0, state.getValue(LAYERS) * 2.0, 16.0);
    }

    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(LAYERS) >= 8 ? Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0) : Block.box(0.0, 0.0, 0.0, 16.0, state.getValue(LAYERS) * 2.0, 16.0);
    }

    /** Only more sand of the same kind stacks onto a layer, other blocks do not replace it (a single layer still gives way). */
    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        int layers = state.getValue(LAYERS);
        if (context.getItemInHand().is(this.asItem()) && layers < 8) {
            return !context.replacingClickedOnBlock() || context.getClickedFace() == net.minecraft.core.Direction.UP;
        }
        return false;
    }
}
