package com.gregtechceu.gtceu.client.model;

import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.model.data.ModelData;

/**
 * Geometry of a model file that becomes a {@link BakedModel}.
 */
public interface GTUnbakedGeometry extends UnbakedGeometry {

    /** @param model the model that this geometry was taken from, which also gives its textures and item transforms */
    BakedModel bakeDynamic(ResolvedModel model, ModelBaker baker, ModelState state);

    /**
     * Used when a vanilla block state or item refers to the model. That only shows the look it has outside of a level.
     */
    @Override
    default QuadCollection bake(TextureSlots textureSlots, ModelBaker baker, ModelState state, ModelDebugName name) {
        if (!(name instanceof ResolvedModel resolved)) return QuadCollection.EMPTY;
        BakedModel model = bakeDynamic(resolved, baker, state);
        QuadCollection.Builder builder = new QuadCollection.Builder();
        for (Direction side : Direction.values()) {
            model.getQuads(null, side, RandomSource.createThreadLocalInstance(42L), ModelData.EMPTY)
                    .forEach(quad -> builder.addCulledFace(side, quad));
        }
        model.getQuads(null, null, RandomSource.createThreadLocalInstance(42L), ModelData.EMPTY)
                .forEach(builder::addUnculledFace);
        return builder.build();
    }
}
