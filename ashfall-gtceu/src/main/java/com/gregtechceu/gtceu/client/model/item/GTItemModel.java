package com.gregtechceu.gtceu.client.model.item;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.model.IBlockEntityRendererBakedModel;
import com.gregtechceu.gtceu.client.renderer.buffer.SubmitBufferSource;

import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.IntList;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.List;
import java.util.function.Consumer;

/** Draws a {@link BakedModel} as an item, along with its {@linkplain IBlockEntityRendererBakedModel moving parts}. */
public class GTItemModel implements ItemModel {

    public static final Identifier ID = GTCEu.id("model");

    /** Stands for "all stacks look the same" in {@link #quads}. */
    private static final Object NO_KEY = new Object();

    private record CachedQuads(ItemQuads quads, Vector3fc[] extents, boolean animated) {

        private static CachedQuads create(List<BakedQuad> quads) {
            boolean animated = false;
            for (BakedQuad quad : quads) {
                animated |= (quad.materialInfo().flags() & BakedQuad.FLAG_ANIMATED) != 0;
            }
            return new CachedQuads(ItemQuads.split(quads), CuboidItemModelWrapper.computeExtents(quads), animated);
        }
    }

    private final BakedModel model;
    private final List<ItemTintSource> tints;
    private final Matrix4fc transformation;
    private final Cache<Object, CachedQuads> quads = CacheBuilder.newBuilder().maximumSize(256).build();

    public GTItemModel(BakedModel model, List<ItemTintSource> tints, Matrix4fc transformation) {
        this.model = model;
        this.tints = tints;
        this.transformation = transformation;
    }

    private CachedQuads getQuads(@Nullable Object key, ItemStack stack) {
        Object cacheKey = key == null ? NO_KEY : key;
        CachedQuads cached = this.quads.getIfPresent(cacheKey);
        if (cached == null) {
            cached = CachedQuads.create(this.model.getItemQuads(stack));
            this.quads.put(cacheKey, cached);
        }
        return cached;
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver,
                       ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner,
                       int seed) {
        output.appendModelIdentityElement(this);
        Object key = this.model.getItemQuadsKey(stack);
        if (key != null) {
            output.appendModelIdentityElement(key);
        }

        CachedQuads cached = getQuads(key, stack);
        ItemStackRenderState.LayerRenderState layer = newLayer(output, displayContext, cached.extents());
        if (stack.hasFoil()) {
            layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
            output.setAnimated();
            output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
        }
        if (!this.tints.isEmpty()) {
            IntList tintLayers = layer.tintLayers();
            for (ItemTintSource source : this.tints) {
                int tint = source.calculate(stack, level, owner == null ? null : owner.asLivingEntity());
                tintLayers.add(tint);
                output.appendModelIdentityElement(tint);
            }
        }
        layer.setQuads(cached.quads());
        if (cached.animated()) {
            output.setAnimated();
        }

        if (this.model instanceof IBlockEntityRendererBakedModel<?> berModel && berModel.rendersItem()) {
            newLayer(output, displayContext, cached.extents()).setupSpecialModel(MovingPartsRenderer.INSTANCE,
                    new MovingParts(berModel, stack.copy(), displayContext));
            output.setAnimated();
        }
    }

    private ItemStackRenderState.LayerRenderState newLayer(ItemStackRenderState output,
                                                           ItemDisplayContext displayContext, Vector3fc[] extents) {
        ItemStackRenderState.LayerRenderState layer = output.newLayer();
        layer.setExtents(() -> extents);
        layer.setLocalTransform(this.transformation);
        layer.setUsesBlockLight(this.model.usesBlockLight());
        layer.setParticleMaterial(new Material.Baked(this.model.getParticleIcon(), false));
        layer.setItemTransform(this.model.getTransforms().getTransform(displayContext));
        return layer;
    }

    private record MovingParts(IBlockEntityRendererBakedModel<?> model, ItemStack stack,
                               ItemDisplayContext displayContext) {}

    private static class MovingPartsRenderer implements SpecialModelRenderer<MovingParts> {

        private static final MovingPartsRenderer INSTANCE = new MovingPartsRenderer();

        @Override
        public void submit(@Nullable MovingParts parts, PoseStack poseStack, SubmitNodeCollector collector,
                           int lightCoords, int overlayCoords, boolean hasFoil, int outlineColor) {
            if (parts == null) return;
            try (SubmitBufferSource buffer = new SubmitBufferSource(collector)) {
                parts.model().renderByItem(parts.stack(), parts.displayContext(), poseStack, buffer, lightCoords,
                        overlayCoords);
            }
        }

        @Override
        public void getExtents(Consumer<Vector3fc> output) {
            output.accept(new Vector3f(0, 0, 0));
            output.accept(new Vector3f(1, 1, 1));
        }

        @Override
        public @Nullable MovingParts extractArgument(ItemStack stack) {
            return null;
        }
    }

    public record Unbaked(Identifier model, List<ItemTintSource> tints) implements ItemModel.Unbaked {

        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Identifier.CODEC.fieldOf("model").forGetter(Unbaked::model),
                ItemTintSources.CODEC.listOf().optionalFieldOf("tints", List.of()).forGetter(Unbaked::tints))
                .apply(instance, Unbaked::new));

        @Override
        public void resolveDependencies(Resolver resolver) {
            resolver.markDependency(this.model);
        }

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
            return new GTItemModel(GTModelBaking.bake(context.blockModelBaker(), this.model,
                    BlockModelRotation.IDENTITY), this.tints, transformation);
        }

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }
    }
}
