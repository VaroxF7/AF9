package com.gregtechceu.gtceu.client.renderer;

import com.gregtechceu.gtceu.client.model.IBlockEntityRendererBakedModel;
import com.gregtechceu.gtceu.client.renderer.buffer.SubmitBufferSource;
import com.gregtechceu.gtceu.client.util.RenderUtil;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the moving parts of block models that implement {@link IBlockEntityRendererBakedModel}.
 */
public class BlockEntityWithBERModelRenderer<T extends BlockEntity>
                                            implements BlockEntityRenderer<T, BlockEntityWithBERModelRenderer.State<T>> {

    public BlockEntityWithBERModelRenderer(BlockEntityRendererProvider.Context context) {}

    public static class State<T extends BlockEntity> extends BlockEntityRenderState {

        public @Nullable T blockEntity;
        public @Nullable IBlockEntityRendererBakedModel<T> model;
        public float partialTick;
    }

    @SuppressWarnings("unchecked")
    private @Nullable IBlockEntityRendererBakedModel<T> getModel(T blockEntity) {
        if (RenderUtil.getModelForState(blockEntity.getBlockState()) instanceof IBlockEntityRendererBakedModel<?> model &&
                (model.getBlockEntityType() == null || model.getBlockEntityType() == blockEntity.getType())) {
            return (IBlockEntityRendererBakedModel<T>) model;
        }
        return null;
    }

    @Override
    public State<T> createRenderState() {
        return new State<>();
    }

    @Override
    public void extractRenderState(T blockEntity, State<T> state, float partialTick, Vec3 cameraPosition,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(blockEntity, state, partialTick, cameraPosition, breakProgress);
        state.blockEntity = blockEntity;
        state.model = getModel(blockEntity);
        state.partialTick = partialTick;
    }

    @Override
    public void submit(State<T> state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.model == null || state.blockEntity == null) return;
        try (SubmitBufferSource buffer = new SubmitBufferSource(collector)) {
            state.model.render(state.blockEntity, state.partialTick, poseStack, buffer,
                    state.lightCoords, OverlayTexture.NO_OVERLAY);
        }
    }

    @Override
    public boolean shouldRenderOffScreen() {
        // decided for each block entity in shouldRender, large multiblocks have to be drawn outside of their own section
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public boolean shouldRender(T blockEntity, Vec3 cameraPos) {
        IBlockEntityRendererBakedModel<T> model = getModel(blockEntity);
        return model != null && model.shouldRender(blockEntity, cameraPos);
    }

    @Override
    public AABB getRenderBoundingBox(T blockEntity) {
        IBlockEntityRendererBakedModel<T> model = getModel(blockEntity);
        return model != null ? model.getRenderBoundingBox(blockEntity) : new AABB(blockEntity.getBlockPos());
    }
}
