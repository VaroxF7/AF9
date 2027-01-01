package com.gregtechceu.gtceu.client.model.ctm;

import com.gregtechceu.gtceu.client.model.QuadListPart;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;

import java.util.ArrayList;
import java.util.List;

/** Adds connected textures to a block model that knows nothing about them. */
public class CTMBlockStateModel extends DelegateBlockStateModel {

    public CTMBlockStateModel(BlockStateModel delegate) {
        super(delegate);
    }

    public BlockStateModel getParent() {
        return this.delegate;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> parts) {
        List<BlockStateModelPart> originalParts = new ArrayList<>();
        super.collectParts(level, pos, state, random, originalParts);

        TextureConnections[] connections = new TextureConnections[Direction.values().length];
        for (Direction side : Direction.values()) {
            connections[side.ordinal()] = TextureConnections.getInstance();
            connections[side.ordinal()].fillSubmapCache(level, pos, state, side);
        }
        for (BlockStateModelPart part : originalParts) {
            parts.add(new QuadListPart(side -> side == null ? part.getQuads(null) :
                    CTMMeshBuilder.buildCTMQuads(connections[side.ordinal()], part.getQuads(side), side),
                    part.useAmbientOcclusion(), part.particleMaterial()));
        }
    }
}
