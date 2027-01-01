package com.gregtechceu.gtceu.client.renderer;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.mui.schema.MutableSchema;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import brachy.modularui.drawable.schema.RenderFilter;
import brachy.modularui.drawable.schema.RenderLevel;
import brachy.modularui.drawable.schema.SchemaMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Draws the blocks a multiblock still needs into the world, slightly smaller than the real ones.
 */
public class PatternPreviewRenderer {

    public static final PatternPreviewRenderer INSTANCE = new PatternPreviewRenderer();

    private static final float BLOCK_SCALE = 0.8f;

    private @Nullable BlockPos controllerPos;
    /** Built on another thread. The one of the last preview is drawn until the new one is done. */
    private @Nullable SchemaMesh mesh;
    private int generation = 0;
    private int timeout = -1;

    public void showPreview(BlockPos controllerPos, MutableSchema schema, RenderFilter renderFilter, int duration) {
        if (!controllerPos.equals(this.controllerPos)) this.mesh = null;
        this.controllerPos = controllerPos;
        this.timeout = duration;

        int current = ++this.generation;
        RenderLevel level = new RenderLevel(schema, renderFilter);
        List<BlockPos> positions = new ArrayList<>();
        schema.forEach(entry -> positions.add(entry.getKey().immutable()));
        CompletableFuture.supplyAsync(() -> SchemaMesh.build(level, positions, false), Util.backgroundExecutor())
                .whenCompleteAsync((result, error) -> {
                    if (current != this.generation) return;
                    if (error != null) {
                        GTCEu.LOGGER.error("Could not build the multiblock preview", error);
                        dispose();
                    } else {
                        this.mesh = result;
                    }
                }, Minecraft.getInstance());
    }

    // Layer to show in the render preview, MAX_INT is show all
    private int layers = Integer.MAX_VALUE;

    public void showPreviewCycleLevel(BlockPos controllerPos, MutableSchema schema, int duration) {
        if (controllerPos.equals(this.controllerPos)) {
            var bounds = schema.getBounds();
            int min = bounds.getFirst().getY();
            int max = bounds.getSecond().getY();
            if (layers == Integer.MAX_VALUE) {
                layers = min;
            } else {
                layers += 1;
                if (layers > max) {
                    layers = Integer.MAX_VALUE;
                }
            }
        } else {
            layers = Integer.MAX_VALUE;
        }
        RenderFilter renderFilter;
        if (layers == Integer.MAX_VALUE) {
            renderFilter = RenderFilter.ALL;
        } else {
            renderFilter = (pos, state) -> pos.getY() == layers;
        }
        showPreview(controllerPos, schema, renderFilter, duration);
    }

    public void clientTick() {
        if (timeout > 0 && --timeout <= 0) {
            dispose();
        }
    }

    public void draw(PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, float partialTick) {
        SchemaMesh mesh = this.mesh;
        if (timeout <= 0 || controllerPos == null || mesh == null) return;

        Vec3 cameraPos = camera.pos;
        poseStack.pushPose();
        poseStack.translate(controllerPos.getX() - cameraPos.x, controllerPos.getY() - cameraPos.y,
                controllerPos.getZ() - cameraPos.z);

        for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
            if (!mesh.hasLayer(layer)) continue;
            RenderType type = switch (layer) {
                case SOLID -> RenderTypes.solidMovingBlock();
                case CUTOUT -> RenderTypes.cutoutMovingBlock();
                case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
            };
            collector.submitCustomGeometry(poseStack, type,
                    (pose, buffer) -> mesh.render(layer, pose, buffer, BLOCK_SCALE));
        }
        renderBlockEntities(mesh, poseStack, collector, camera, partialTick);

        poseStack.popPose();
    }

    private void renderBlockEntities(SchemaMesh mesh, PoseStack poseStack, SubmitNodeCollector collector,
                                     CameraRenderState camera, float partialTick) {
        if (mesh.blockEntities().isEmpty() || controllerPos == null) return;

        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        // the block entities have positions that are relative to the controller
        dispatcher.prepare(camera.pos.subtract(Vec3.atLowerCornerOf(controllerPos)));
        for (BlockEntity blockEntity : mesh.blockEntities()) {
            BlockEntityRenderState state = dispatcher.tryExtractRenderState(blockEntity, partialTick, null, false);
            if (state == null) state = dispatcher.tryExtractRenderState(blockEntity, partialTick, null, true);
            if (state == null) continue;

            BlockPos pos = blockEntity.getBlockPos();
            poseStack.pushPose();
            poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
            dispatcher.submit(state, poseStack, collector, camera);
            poseStack.popPose();
        }
        dispatcher.prepare(camera.pos);
    }

    public void dispose() {
        this.generation++;
        this.mesh = null;
        this.controllerPos = null;
        this.timeout = -1;
    }
}
