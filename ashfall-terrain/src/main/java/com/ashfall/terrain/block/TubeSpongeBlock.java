package com.ashfall.terrain.block;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** A cluster of tube sponges. All sponges of a group have one colour; one that is planted beside others takes theirs. */
public class TubeSpongeBlock extends SeaPlantBlock {

    public enum Colour implements StringRepresentable {
        VIOLET, YELLOW, ROSE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Colour> COLOUR = EnumProperty.create("colour", Colour.class);

    public TubeSpongeBlock(Properties properties, double height) {
        super(properties, height);
        registerDefaultState(stateDefinition.any().setValue(COLOUR, Colour.VIOLET));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COLOUR);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState beside = context.getLevel().getBlockState(context.getClickedPos().relative(d));
            if (beside.is(this)) return state.setValue(COLOUR, beside.getValue(COLOUR));
        }
        return state.setValue(COLOUR, Colour.values()[context.getLevel().getRandom().nextInt(Colour.values().length)]);
    }
}
