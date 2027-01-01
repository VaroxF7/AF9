package com.ashfall.terrain.block;

import net.minecraft.world.level.LevelReader;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Two-block underwater plant (tall eelgrass). Pick-block and drops give the smaller item. */
public class TallSeaPlantBlock extends TallSeagrassBlock {

    private final Supplier<? extends Item> item;

    public TallSeaPlantBlock(Properties properties, Supplier<? extends Item> item) {
        super(properties);
        this.item = item;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return new ItemStack(item.get());
    }
}
