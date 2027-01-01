package com.gregtechceu.gtceu.client.renderer.fluid;

import com.gregtechceu.gtceu.api.fluids.FluidProperties;
import com.gregtechceu.gtceu.config.ConfigHolder;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.fluid.CustomFluidRenderer;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Draws fluids that are lighter than air upside down.
 * <p>
 * The game's renderer is given a view of the world that is mirrored vertically around the fluid block, and the faces it
 * creates are mirrored back.
 */
public final class InvertedFluidRenderer implements CustomFluidRenderer {

    public static final InvertedFluidRenderer INSTANCE = new InvertedFluidRenderer();

    private InvertedFluidRenderer() {}

    @Override
    public boolean renderFluid(FluidRenderer fluidRenderer, FluidState fluidState, BlockAndTintGetter level,
                               BlockPos pos, FluidRenderer.Output output, BlockState blockState) {
        if (level instanceof MirroredLevel) {
            // this is the call from below, let the fluid renderer continue as normal
            return false;
        }
        // config isn't enabled -> use normal rendering
        if (!ConfigHolder.INSTANCE.gameplay.lowDensityFluidsFlowUp ||
                !ConfigHolder.INSTANCE.client.lowDensityFluidsRenderUpsideDown) {
            return false;
        }
        // fluid isn't lighter than air -> use normal rendering
        if (!FluidProperties.isLighterThanAir(fluidState.getType())) {
            return false;
        }

        fluidRenderer.tesselate(new MirroredLevel(level, pos.getY()), pos,
                (layer, x, y, z, quad, color, brightness, light) -> output.put(layer, x, y, z, mirror(quad), color,
                        brightness, light),
                blockState, fluidState);
        return true;
    }

    private static BakedQuad mirror(BakedQuad quad) {
        Direction direction = quad.direction();
        if (direction.getAxis() == Direction.Axis.Y) {
            direction = direction.getOpposite();
        }
        // mirroring turns the faces inside out, so the order of the vertices has to be reversed as well
        return new BakedQuad(mirror(quad.position3()), mirror(quad.position2()),
                mirror(quad.position1()), mirror(quad.position0()),
                quad.packedUV3(), quad.packedUV2(), quad.packedUV1(), quad.packedUV0(),
                direction, quad.materialInfo());
    }

    private static Vector3fc mirror(Vector3fc position) {
        return new Vector3f(position.x(), 1.0f - position.y(), position.z());
    }

    private record MirroredLevel(BlockAndTintGetter level, int centerY) implements BlockAndTintGetter {

        private BlockPos mirror(BlockPos pos) {
            return pos.getY() == centerY ? pos : new BlockPos(pos.getX(), 2 * centerY - pos.getY(), pos.getZ());
        }

        @Override
        public CardinalLighting cardinalLighting() {
            return level.cardinalLighting();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver color) {
            return level.getBlockTint(mirror(pos), color);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override
        public int getBrightness(net.minecraft.world.level.LightLayer layer, BlockPos pos) {
            return level.getBrightness(layer, mirror(pos));
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darkening) {
            return level.getRawBrightness(mirror(pos), darkening);
        }

        @Override
        public boolean canSeeSky(BlockPos pos) {
            return level.canSeeSky(mirror(pos));
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return level.getBlockEntity(mirror(pos));
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return level.getBlockState(mirror(pos));
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return level.getFluidState(mirror(pos));
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinY() {
            return level.getMinY();
        }
    }
}
