package com.gregtechceu.gtceu.client.model.item;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.util.RenderUtil;
import com.gregtechceu.gtceu.common.block.LampBlock;
import com.gregtechceu.gtceu.common.data.item.GTDataComponents;
import com.gregtechceu.gtceu.common.item.LampBlockItem;

import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;

import java.util.List;

/**
 * Shows lamp items as the block state that they will be placed as.
 * Without it, all item variants would look like the default 'lit, with bloom' one.
 */
public record LampItemModel(BakedModel base) implements BakedModel {

    public static final Identifier ID = GTCEu.id("lamp");

    private static @Nullable BlockState getState(ItemStack stack) {
        if (!(stack.getItem() instanceof LampBlockItem item)) return null;
        LampBlockItem.LampData data = stack.getOrDefault(GTDataComponents.LAMP_DATA, LampBlockItem.LampData.EMPTY);
        return item.getBlock().defaultBlockState()
                .setValue(LampBlock.INVERTED, data.inverted())
                .setValue(LampBlock.BLOOM, data.bloom())
                .setValue(LampBlock.LIGHT, data.lit());
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData modelData) {
        return base.getQuads(state, side, rand, modelData);
    }

    @Override
    public List<BakedQuad> getItemQuads(ItemStack stack) {
        BlockState state = getState(stack);
        return state == null ? base.getItemQuads(stack) : RenderUtil.getModelForState(state).getItemQuads(stack);
    }

    @Override
    public @Nullable Object getItemQuadsKey(ItemStack stack) {
        return getState(stack);
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return base.getParticleIcon();
    }

    @Override
    public ItemTransforms getTransforms() {
        return base.getTransforms();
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
            return new GTItemModel(new LampItemModel(GTModelBaking.bake(context.blockModelBaker(), this.model,
                    BlockModelRotation.IDENTITY)), this.tints, transformation);
        }

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }
    }
}
