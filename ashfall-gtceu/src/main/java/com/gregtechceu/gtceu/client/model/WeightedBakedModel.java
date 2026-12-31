package com.gregtechceu.gtceu.client.model;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Picks one of several models at random for every block. */
public record WeightedBakedModel(WeightedList<BakedModel> models) implements BakedModel {

    private BakedModel first() {
        return models.unwrap().getFirst().value();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData modelData) {
        return models.getRandomOrThrow(rand).getQuads(state, side, rand, modelData);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        return first().getModelData(level, pos, state, modelData);
    }

    @Override
    public boolean useAmbientOcclusion() {
        return first().useAmbientOcclusion();
    }

    @Override
    public boolean usesBlockLight() {
        return first().usesBlockLight();
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return first().getParticleIcon();
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData modelData) {
        return first().getParticleIcon(modelData);
    }

    @Override
    public ItemTransforms getTransforms() {
        return first().getTransforms();
    }
}
