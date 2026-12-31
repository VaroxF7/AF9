package com.gregtechceu.gtceu.client.model;

import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DynamicBlockStateModel;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;
import net.neoforged.neoforge.model.data.ModelData;

import com.mojang.math.OctahedralGroup;
import com.mojang.math.Quadrant;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/** Draws a {@link BakedModel} as a block in the world. */
public record GTBlockStateModel(BakedModel model) implements DynamicBlockStateModel {

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> parts) {
        ModelData modelData = this.model.getModelData(level, pos, state, level.getModelData(pos));
        long seed = random.nextLong();
        parts.add(new QuadListPart(side -> {
            random.setSeed(seed);
            return this.model.getQuads(state, side, random, modelData);
        }, this.model.useAmbientOcclusion(), new Material.Baked(this.model.getParticleIcon(modelData), false)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public Material.Baked particleMaterial() {
        return new Material.Baked(this.model.getParticleIcon(), false);
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        ModelData modelData = this.model.getModelData(level, pos, state, level.getModelData(pos));
        return new Material.Baked(this.model.getParticleIcon(modelData), false);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int materialFlags() {
        return 0;
    }

    @Override
    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        List<BlockStateModelPart> parts = new java.util.ArrayList<>(1);
        collectParts(level, pos, state, RandomSource.createThreadLocalInstance(state.getSeed(pos)), parts);
        return parts.getFirst().materialFlags();
    }

    /**
     * The entry of a block state file:
     * {@code {"type": "gtceu:model", "model": "...", "x": 90, "y": 90, "z": 90, "uvlock": true}}.
     */
    public record Unbaked(Identifier model, Quadrant x, Quadrant y, Quadrant z, boolean uvLock)
            implements CustomUnbakedBlockStateModel {

        public static final Identifier ID = GTCEu.id("model");
        public static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Identifier.CODEC.fieldOf("model").forGetter(Unbaked::model),
                Quadrant.CODEC.optionalFieldOf("x", Quadrant.R0).forGetter(Unbaked::x),
                Quadrant.CODEC.optionalFieldOf("y", Quadrant.R0).forGetter(Unbaked::y),
                Quadrant.CODEC.optionalFieldOf("z", Quadrant.R0).forGetter(Unbaked::z),
                Codec.BOOL.optionalFieldOf("uvlock", false).forGetter(Unbaked::uvLock))
                .apply(instance, Unbaked::new));

        public static ModelState createModelState(Quadrant x, Quadrant y, Quadrant z, boolean uvLock) {
            BlockModelRotation rotation = BlockModelRotation.get(rotation(x, y, z));
            return uvLock ? rotation.withUvLock() : rotation;
        }

        public static OctahedralGroup rotation(Quadrant x, Quadrant y, Quadrant z) {
            return Quadrant.fromXYZAngles(x, y, z);
        }

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            ModelState state = createModelState(this.x, this.y, this.z, this.uvLock);
            return new GTBlockStateModel(GTModelBaking.bake(baker, this.model, state));
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
            resolver.markDependency(this.model);
        }

        @Override
        public MapCodec<Unbaked> codec() {
            return CODEC;
        }
    }
}
