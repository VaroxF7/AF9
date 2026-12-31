package com.gregtechceu.gtceu.client.model;

import net.minecraft.client.resources.model.cuboid.MissingCuboidModel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

import com.mojang.datafixers.util.Either;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Turns model files into {@link BakedModel}s. */
@UtilityClass
public class GTModelBaking {

    public static BakedModel bake(ModelBaker baker, Identifier model, ModelState state) {
        return bake(baker, baker.getModel(model), state);
    }

    /** @param model a model file, or a model that is written directly into another one */
    public static BakedModel bake(ModelBaker baker, Either<Identifier, UnbakedModel> model, ModelState state) {
        return bake(baker, model.map(baker::getModel, inline -> new InlineModel(inline,
                inline.parent() == null ? null : baker.getModel(inline.parent()))), state);
    }

    public static BakedModel bake(ModelBaker baker, ResolvedModel model, ModelState state) {
        if (model.getTopGeometry() instanceof GTUnbakedGeometry geometry) {
            return geometry.bakeDynamic(model, baker, state);
        }
        TextureSlots textures = model.getTopTextureSlots();
        return new StaticModel(model.bakeTopGeometry(textures, baker, state), model.getTopAmbientOcclusion(),
                model.getTopGuiLight().lightLikeBlock(), getParticleIcon(model, textures, baker),
                model.getTopTransforms());
    }

    /** Parts of a bigger model often have no particle texture, which is fine as the bigger model has one. */
    private static TextureAtlasSprite getParticleIcon(ResolvedModel model, TextureSlots textures, ModelBaker baker) {
        if (textures.getMaterial(UnbakedModel.PARTICLE_TEXTURE_REFERENCE) != null) {
            return model.resolveParticleMaterial(textures, baker).sprite();
        }
        return baker.getModel(MissingCuboidModel.LOCATION).resolveParticleMaterial(
                baker.getModel(MissingCuboidModel.LOCATION).getTopTextureSlots(), baker).sprite();
    }

    /** Asks the game to load everything that {@link #bake(ModelBaker, Either, ModelState)} will need. */
    public static void resolveDependencies(Either<Identifier, UnbakedModel> model, ResolvableModel.Resolver resolver) {
        model.ifLeft(resolver::markDependency).ifRight(inline -> {
            if (inline.parent() != null) resolver.markDependency(inline.parent());
            inline.resolveDependencies(resolver);
        });
    }

    /** The GregTech model behind a block state model, or a view of it if it is of another kind. */
    public static BakedModel of(BlockStateModel model) {
        return model instanceof GTBlockStateModel(BakedModel gtModel) ? gtModel : new BlockStateModelView(model);
    }

    private record InlineModel(UnbakedModel wrapped, @Nullable ResolvedModel parent) implements ResolvedModel {

        @Override
        public String debugName() {
            return parent == null ? "inline model" : "inline model with parent " + parent.debugName();
        }
    }

    private record StaticModel(QuadCollection quads, boolean useAmbientOcclusion, boolean usesBlockLight,
                               TextureAtlasSprite particleIcon, ItemTransforms transforms) implements BakedModel {

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData modelData) {
            return quads.getQuads(side);
        }

        @Override
        public TextureAtlasSprite getParticleIcon() {
            return particleIcon;
        }

        @Override
        public ItemTransforms getTransforms() {
            return transforms;
        }
    }

    private record BlockStateModelView(BlockStateModel model) implements BakedModel {

        private List<BlockStateModelPart> collectParts(@Nullable BlockState state, RandomSource random,
                                                       ModelData modelData) {
            List<BlockStateModelPart> parts = new ArrayList<>();
            BlockAndTintGetter level = modelData.get(GTModelProperties.LEVEL);
            BlockPos pos = modelData.get(GTModelProperties.POS);
            if (level != null && pos != null && state != null) {
                model.collectParts(level, pos, state, random, parts);
            } else {
                model.collectParts(random, parts);
            }
            return parts;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData modelData) {
            List<BlockStateModelPart> parts = collectParts(state, rand, modelData);
            if (parts.size() == 1) return parts.getFirst().getQuads(side);
            List<BakedQuad> quads = new ArrayList<>();
            for (BlockStateModelPart part : parts) {
                quads.addAll(part.getQuads(side));
            }
            return quads;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
            return modelData.derive()
                    .with(GTModelProperties.LEVEL, level)
                    .with(GTModelProperties.POS, pos)
                    .build();
        }

        @Override
        @SuppressWarnings("deprecation")
        public TextureAtlasSprite getParticleIcon() {
            return model.particleMaterial().sprite();
        }
    }
}
