package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.LevelReader;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraSeaBlocks;

/**
 * A layer of the sea floor with a plant growing out of it, since a plant and a layer cannot share a block otherwise: the lowest block of the plant, its foot in the
 * sand. Only the generator places it ({@link com.ashfall.terrain.worldgen.TerraSeaLayers}); it has no item. Breaking it takes the plant and leaves the layer.
 */
public class PlantedLayerBlock extends SandLayerBlock {

    /** What grows here: the lowest block of the plant of the same name. */
    public enum Plant implements net.minecraft.util.StringRepresentable {
        SEAGRASS(() -> Blocks.SEAGRASS), TALL_SEAGRASS(() -> Blocks.TALL_SEAGRASS), EELGRASS(TerraBlocks.EELGRASS), TALL_EELGRASS(TerraBlocks.TALL_EELGRASS),
        RED_SEAGRASS(TerraSeaBlocks.RED_SEAGRASS), SUGAR_KELP(TerraSeaBlocks.SUGAR_KELP), SEA_PEN(TerraSeaBlocks.SEA_PEN), STARFISH(TerraSeaBlocks.STARFISH),
        KELP(() -> Blocks.KELP_PLANT), GOLDEN_KELP(TerraBlocks.GOLDEN_KELP_PLANT), GIANT_KELP(TerraSeaBlocks.GIANT_KELP_PLANT);

        private final Supplier<Block> block;

        Plant(Supplier<Block> block) {
            this.block = block;
        }

        public Block block() {
            return block.get();
        }

        /** Two blocks high: a {@link SeaGrassTopBlock} stands on it. */
        public boolean tall() {
            return this == TALL_SEAGRASS || this == TALL_EELGRASS;
        }

        /** A stalk that goes on over it. */
        public boolean kelp() {
            return this == KELP || this == GOLDEN_KELP || this == GIANT_KELP;
        }

        /** The plant whose lowest block a state is, or null. */
        public static Plant of(BlockState state) {
            for (Plant plant : values()) {
                if (!state.is(plant.block())) continue;
                return plant.tall() && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? null : plant;
            }
            return null;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Plant> PLANT = EnumProperty.create("plant", Plant.class);

    private final Supplier<? extends Block> layer;

    public PlantedLayerBlock(Properties properties, Supplier<? extends Block> layer) {
        super(properties);
        this.layer = layer;
        registerDefaultState(defaultBlockState().setValue(PLANT, Plant.SEAGRASS).setValue(WATERLOGGED, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder.add(PLANT));
    }

    /** The layer without its plant. */
    private BlockState bare(BlockState state) {
        return layer.get().defaultBlockState().setValue(LAYERS, state.getValue(LAYERS)).setValue(WATERLOGGED, state.getValue(WATERLOGGED));
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.item.ItemStack toolStack, boolean willHarvest, FluidState fluid) {
        playerWillDestroy(level, pos, state, player);
        return level.setBlock(pos, bare(state), level.isClientSide() ? Block.UPDATE_ALL_IMMEDIATE : Block.UPDATE_ALL);
    }

    /** A tall grass that lost its upper half is a short one, and a stalk of kelp that was cut here is gone. */
    @Override
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        BlockState now = super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
        if (direction != Direction.UP || !now.is(this)) return now;
        Plant plant = now.getValue(PLANT);
        if (plant.kelp()) return neighbor.getBlock() instanceof GrowingPlantBlock ? now : bare(now);
        if (plant.tall() && !(neighbor.getBlock() instanceof SeaGrassTopBlock)) return now.setValue(PLANT, plant == Plant.TALL_SEAGRASS ? Plant.SEAGRASS : Plant.EELGRASS);
        return now;
    }

    /** One can walk through the plant, but reaches it anywhere in its block. */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PLANT) == Plant.STARFISH ? super.getShape(state, level, pos, context) : Shapes.block();
    }

    /** Carries the stalk of a kelp, which wants a full block under it. */
    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(PLANT).kelp() ? Shapes.block() : super.getBlockSupportShape(state, level, pos);
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return false;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return state.getValue(PLANT).block().defaultBlockState().getCloneItemStack(level, pos, includeData);
    }
}
