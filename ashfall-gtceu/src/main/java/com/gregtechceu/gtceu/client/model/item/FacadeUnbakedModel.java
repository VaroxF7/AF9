package com.gregtechceu.gtceu.client.model.item;

import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.model.GTUnbakedGeometry;
import com.gregtechceu.gtceu.client.renderer.cover.FacadeCoverRenderer;
import com.gregtechceu.gtceu.common.item.behavior.FacadeItemBehaviour;

import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.AbstractUnbakedModel;
import net.neoforged.neoforge.client.model.StandardModelParameters;
import net.neoforged.neoforge.client.model.UnbakedModelLoader;
import net.neoforged.neoforge.model.data.ModelData;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.datafixers.util.Either;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The model of the facade item: a plate with the front of the block that is stored in the stack. */
public class FacadeUnbakedModel extends AbstractUnbakedModel implements GTUnbakedGeometry {

    private final UnbakedModel defaultModel;

    private FacadeUnbakedModel(StandardModelParameters parameters, UnbakedModel defaultModel) {
        super(parameters);
        this.defaultModel = defaultModel;
    }

    @Override
    public UnbakedGeometry geometry() {
        return this;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
        GTModelBaking.resolveDependencies(Either.right(this.defaultModel), resolver);
    }

    @Override
    public BakedModel bakeDynamic(ResolvedModel model, ModelBaker baker, ModelState modelState) {
        return new Baked(GTModelBaking.bake(baker, Either.right(this.defaultModel), modelState));
    }

    private record Baked(BakedModel plate) implements BakedModel {

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData modelData) {
            return plate.getQuads(state, side, rand, modelData);
        }

        @Override
        public List<BakedQuad> getItemQuads(ItemStack stack) {
            List<BakedQuad> quads = new ArrayList<>(plate.getItemQuads(stack));
            BlockState facadeState = FacadeItemBehaviour.getFacadeStateNullable(stack);
            if (facadeState != null) {
                quads.addAll(FacadeCoverRenderer.createItemQuads(facadeState));
            }
            return quads;
        }

        @Override
        public @Nullable Object getItemQuadsKey(ItemStack stack) {
            return FacadeItemBehaviour.getFacadeStateNullable(stack);
        }

        @Override
        public boolean useAmbientOcclusion() {
            return plate.useAmbientOcclusion();
        }

        @Override
        public boolean usesBlockLight() {
            return plate.usesBlockLight();
        }

        @Override
        public TextureAtlasSprite getParticleIcon() {
            return plate.getParticleIcon();
        }

        @Override
        public ItemTransforms getTransforms() {
            return plate.getTransforms();
        }
    }

    public static class Loader implements UnbakedModelLoader<FacadeUnbakedModel> {

        public static final Loader INSTANCE = new Loader();

        protected Loader() {}

        @Override
        public FacadeUnbakedModel read(JsonObject json, JsonDeserializationContext context) throws JsonParseException {
            return new FacadeUnbakedModel(StandardModelParameters.parse(json, context),
                    CuboidModel.GSON.fromJson(json.get("default_model"), UnbakedModel.class));
        }
    }
}
