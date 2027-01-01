package com.gregtechceu.gtceu.client.model;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A baked model that can build its quads from the state of the world.
 * <p>
 * Minecraft splits block models ({@link net.minecraft.client.renderer.block.dispatch.BlockStateModel}) and item models
 * ({@link net.minecraft.client.renderer.item.ItemModel}). GregTech's machine, pipe and cover models are used as both and
 * nest into each other, so they are written against this interface.
 * {@link GTBlockStateModel} and {@link com.gregtechceu.gtceu.client.model.item.GTItemModel} connect them to the game.
 */
public interface BakedModel {

    /**
     * @param side the block face the quads may be culled against, or null for the quads that are never culled
     */
    List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData modelData);

    /**
     * Collects everything {@link #getQuads} needs to know about the position the model is drawn at.
     */
    default ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        return modelData;
    }

    default boolean useAmbientOcclusion() {
        return true;
    }

    /** Whether items with this model are lit like blocks in the inventory. */
    default boolean usesBlockLight() {
        return true;
    }

    TextureAtlasSprite getParticleIcon();

    default TextureAtlasSprite getParticleIcon(ModelData modelData) {
        return getParticleIcon();
    }

    /** All quads that are drawn when an item uses this model. */
    default List<BakedQuad> getItemQuads(ItemStack stack) {
        List<BakedQuad> quads = new ArrayList<>();
        RandomSource random = RandomSource.createThreadLocalInstance();
        for (Direction side : Direction.values()) {
            random.setSeed(42L);
            quads.addAll(getQuads(null, side, random, ModelData.EMPTY));
        }
        random.setSeed(42L);
        quads.addAll(getQuads(null, null, random, ModelData.EMPTY));
        return quads;
    }

    /**
     * What {@link #getItemQuads} looks at in the stack, or null if all stacks look the same. Must have an
     * {@code equals} method.
     */
    default @Nullable Object getItemQuadsKey(ItemStack stack) {
        return null;
    }

    default ItemTransforms getTransforms() {
        return ItemTransforms.NO_TRANSFORMS;
    }
}
