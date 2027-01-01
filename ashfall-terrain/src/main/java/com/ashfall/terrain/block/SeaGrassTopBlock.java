package com.ashfall.terrain.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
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
    public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return canSurvive(state, level, pos) ? super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random) : Blocks.WATER.defaultBlockState();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return new ItemStack(item.get());
    }
}
