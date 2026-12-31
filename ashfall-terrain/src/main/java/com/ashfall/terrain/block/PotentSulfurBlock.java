package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import com.ashfall.terrain.TerraSulfurBlocks;

/** Sulfur that gives off gas under one to four blocks of still water, and drives a geyser when it lies on magma or lava. The work is done by {@link PotentSulfurBlockEntity}. */
public class PotentSulfurBlock extends BaseEntityBlock {

    public enum Activity implements StringRepresentable {
        /** no water over it, or too much */
        DRY("dry"),
        /** gas rises through the water */
        BUBBLING("bubbling"),
        ERUPTING("erupting");

        private final String name;

        Activity(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public static final EnumProperty<Activity> ACTIVITY = EnumProperty.create("activity", Activity.class);

    public PotentSulfurBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any().setValue(ACTIVITY, Activity.DRY));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVITY);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PotentSulfurBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TerraSulfurBlocks.POTENT_SULFUR_ENTITY.get(),
                level.isClientSide() ? PotentSulfurBlockEntity::clientTick : PotentSulfurBlockEntity::serverTick);
    }
}
