package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import com.ashfall.terrain.TerraHotSpringBlocks;

/** The mouth of a geyser: steams, and every minute or two throws up a column of water and steam ({@link GeyserVentBlockEntity}). Only a sight, it moves and hurts nothing. */
public class GeyserVentBlock extends BaseEntityBlock {

    public GeyserVentBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GeyserVentBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? createTickerHelper(type, TerraHotSpringBlocks.GEYSER_VENT_ENTITY.get(), GeyserVentBlockEntity::clientTick) : null;
    }
}
