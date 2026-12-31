package com.gregtechceu.gtceu.client.model.machine.multipart;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.client.model.GTModelProperties;
import com.gregtechceu.gtceu.client.model.machine.MachineRenderState;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import com.gregtechceu.gtceu.client.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.model.data.ModelData;
import net.neoforged.neoforge.model.data.ModelProperty;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.common.util.strategy.IdentityStrategy;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import static com.gregtechceu.gtceu.api.machine.MetaMachine.*;

public class MultiPartBakedModel implements BakedModel {

    private static final ModelProperty<Map<BakedModel, ModelData>> MULTI_PART_DATA_PROPERTY = new ModelProperty<>();

    private final List<Pair<Predicate<MachineRenderState>, BakedModel>> selectors;
    protected final boolean hasAmbientOcclusion;
    @Accessors(fluent = true)
    @Getter
    protected final boolean usesBlockLight;
    @Getter
    protected final TextureAtlasSprite particleIcon;
    @Getter
    protected final ItemTransforms transforms;
    private final Map<MachineRenderState, BitSet> selectorCache = new ConcurrentHashMap<>();
    private final BakedModel defaultModel;

    @SuppressWarnings("deprecation")
    public MultiPartBakedModel(List<Pair<Predicate<MachineRenderState>, BakedModel>> selectors) {
        this.selectors = selectors;
        BakedModel defaultModel = selectors.getFirst().getRight();
        this.defaultModel = defaultModel;
        this.hasAmbientOcclusion = defaultModel.useAmbientOcclusion();
        this.usesBlockLight = defaultModel.usesBlockLight();
        this.particleIcon = defaultModel.getParticleIcon();
        this.transforms = defaultModel.getTransforms();
    }

    public BitSet getSelectors(MachineRenderState state) {
        // chunks are built on several threads at once
        return this.selectorCache.computeIfAbsent(state, renderState -> {
            BitSet bitset = new BitSet();
            for (int i = 0; i < this.selectors.size(); ++i) {
                if (this.selectors.get(i).getLeft().test(renderState)) {
                    bitset.set(i);
                }
            }
            return bitset;
        });
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                    RandomSource rand, ModelData modelData) {
        return defaultModel.getQuads(state, side, rand, modelData);
    }

    public List<BakedQuad> getMachineQuads(MachineDefinition definition, MachineRenderState renderState,
                                           @Nullable BlockState blockState, @Nullable Direction direction,
                                           RandomSource random, ModelData modelData) {
        if (blockState == null) blockState = definition.defaultBlockState();

        BitSet bitset = getSelectors(renderState);
        List<BakedQuad> quads = new LinkedList<>();
        long k = random.nextLong();

        for (int j = 0; j < bitset.length(); ++j) {
            if (bitset.get(j)) {
                var model = this.selectors.get(j).getRight();

                ModelData partData = resolveMultipartData(modelData, model);
                quads.addAll(model.getQuads(blockState, direction, RandomSource.create(k), partData));
            }
        }

        return quads;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData.Builder builder = modelData.derive()
                .with(GTModelProperties.LEVEL, level)
                .with(GTModelProperties.POS, pos);

        var machine = MetaMachine.getMachine(level, pos);
        if (machine == null) return builder.build();

        addMachineModelData(machine.getRenderState(), level, pos, state, modelData, builder);
        return builder.build();
    }

    public void addMachineModelData(MachineRenderState renderState, BlockAndTintGetter level, BlockPos pos,
                                    BlockState state, ModelData baseData, ModelData.Builder builder) {
        // Don't allocate memory if no submodel changes the model data
        Map<BakedModel, ModelData> dataMap = null;

        BitSet selected = getSelectors(renderState);

        for (int i = 0; i < selected.length(); ++i) {
            if (selected.get(i)) {
                var model = selectors.get(i).getRight();
                var data = model.getModelData(level, pos, state, baseData);

                if (data != baseData) {
                    if (dataMap == null)
                        dataMap = new IdentityHashMap<>();

                    dataMap.put(model, data);
                }
            }
        }
        if (dataMap != null) {
            builder.with(MULTI_PART_DATA_PROPERTY, dataMap);
        }
    }

    @Override
    public boolean useAmbientOcclusion() {
        return this.hasAmbientOcclusion;
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData modelData) {
        BlockAndTintGetter level = modelData.get(GTModelProperties.LEVEL);
        BlockPos pos = modelData.get(GTModelProperties.POS);

        var machine = (level == null || pos == null) ? null : MetaMachine.getMachine(level, pos);
        if (machine != null) return getParticleIcon(machine.getRenderState(), modelData);
        else return this.defaultModel.getParticleIcon(modelData);
    }

    public TextureAtlasSprite getParticleIcon(@NotNull MachineRenderState renderState, ModelData modelData) {
        var selectors = getSelectors(renderState);
        for (int i = 0; i < selectors.length(); i++) {
            if (selectors.get(i)) {
                BakedModel model = this.selectors.get(i).getRight();
                ModelData partData = resolveMultipartData(modelData, model);

                return model.getParticleIcon(partData);
            }
        }
        return this.defaultModel.getParticleIcon(modelData);
    }

    public static ModelData resolveMultipartData(ModelData modelData, BakedModel model) {
        var multipartData = modelData.get(MULTI_PART_DATA_PROPERTY);
        if (multipartData == null) {
            return modelData;
        }
        var partData = multipartData.get(model);
        return partData != null ? partData : modelData;
    }

    public static class Builder {

        private final List<Pair<Predicate<MachineRenderState>, BakedModel>> selectors = new ArrayList<>();

        public void add(Predicate<MachineRenderState> predicate, BakedModel model) {
            this.selectors.add(Pair.of(predicate, model));
        }

        public MultiPartBakedModel build() {
            return new MultiPartBakedModel(this.selectors);
        }
    }
}
