package com.ashfall.terrain.block;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The upper half of a tall sea grass that grows out of a {@link PlantedLayerBlock}. */
public class SeaGrassTopBlock extends SeaPlantBlock {

    private final PlantedLayerBlock.Plant plant;
    private final Supplier<? extends ItemLike> item;

    public SeaGrassTopBlock(Properties properties, PlantedLayerBlock.Plant plant, Supplier<? extends ItemLike> item) {
        super(properties, 15.0D);
        this.plant = plant;
        this.item = item;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return below.getBlock() instanceof PlantedLayerBlock && below.getValue(PlantedLayerBlock.PLANT) == plant;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return canSurvive(state, level, pos) ? super.updateShape(state, direction, neighbor, level, pos, neighborPos) : Blocks.WATER.defaultBlockState();
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(item.get());
    }
}
