package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.WorkingArea;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/** Draws the working area of a loader as a box of lines while its screen's button has it switched on. */
public class WorkingAreaRenderer<T extends BlockEntity & WorkingArea> implements BlockEntityRenderer<T> {

    public WorkingAreaRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public boolean shouldRenderOffScreen(T blockEntity) {
        return true;
    }

    @Override
    public void render(T blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        if (!blockEntity.isWorkingAreaVisible()) return;
        AABB box = blockEntity.getWorkingArea(BlockPos.ZERO);
        LevelRenderer.renderLineBox(poseStack, buffers.getBuffer(RenderType.lines()), box, 0.16F, 0.58F, 0.8F, 1F);
    }
}
