package com.blakebr0.mysticalagriculture.client.tesr.renderer;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.client.tesr.state.EssenceVesselRenderState;
import com.blakebr0.mysticalagriculture.crafting.EssenceVesselColorManager;
import com.blakebr0.mysticalagriculture.tileentity.EssenceVesselTileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class EssenceVesselRenderer implements BlockEntityRenderer<EssenceVesselTileEntity, EssenceVesselRenderState> {
    private static final Identifier VESSEL_CONTENT_TEXTURE = MysticalAgriculture.resource("block/essence_vessel_contents");

    public EssenceVesselRenderer(BlockEntityRendererProvider.Context context) { }

    @Override
    public EssenceVesselRenderState createRenderState() {
        return new EssenceVesselRenderState();
    }

    @Override
    public void extractRenderState(EssenceVesselTileEntity tile, EssenceVesselRenderState state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(tile, state, partialTicks, cameraPosition, breakProgress);

        var inventory = tile.getInventory();

        state.itemResource = inventory.getResource(0);
        state.fillPercentage = (float) inventory.getAmountAsInt(0) / (float) inventory.getSlotLimit(0);
    }

    @Override
    public void submit(EssenceVesselRenderState state, PoseStack matrix, SubmitNodeCollector submitNodeCollector, CameraRenderState camera) {
        if (!state.itemResource.isEmpty()) {
            var sprite = Minecraft.getInstance()
                    .getAtlasManager()
                    .getAtlasOrThrow(AtlasIds.BLOCKS)
                    .getSprite(VESSEL_CONTENT_TEXTURE);

            float filledAmount = 0.4f * state.fillPercentage;
            float textureOffset = ((16.0f - (11.0f * state.fillPercentage)) / 16.0F);
            var color = EssenceVesselColorManager.INSTANCE.getColor(state.itemResource);

            // top
            submitNodeCollector.submitCustomGeometry(matrix, RenderTypes.solidMovingBlock(), (pose, builder) -> {
                addVertex(builder, pose, 0.2f, 0.75f + filledAmount, 0.8f, sprite.getU0(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 0.75f + filledAmount, 0.8f, sprite.getU1(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 0.75f + filledAmount, 0.2f, sprite.getU1(), sprite.getV0(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f, 0.75f + filledAmount, 0.2f, sprite.getU0(), sprite.getV0(), color, state.lightCoords);
            });

            matrix.pushPose();
            matrix.translate(0, 1, 1);
            matrix.rotateDegrees(Axis.XP, 180);

            // bottom
            submitNodeCollector.submitCustomGeometry(matrix, RenderTypes.solidMovingBlock(), (pose, builder) -> {
                addVertex(builder, pose, 0.2f, 0.25f, 0.8f, sprite.getU0(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 0.25f, 0.8f, sprite.getU1(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 0.25f, 0.2f, sprite.getU1(), sprite.getV0(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f, 0.25f, 0.2f, sprite.getU0(), sprite.getV0(), color, state.lightCoords);
            });

            matrix.popPose();
            matrix.pushPose();

            matrix.translate(1.2, 0.55, 0);
            matrix.rotateDegrees(Axis.ZP, 90);

            // west
            submitNodeCollector.submitCustomGeometry(matrix, RenderTypes.solidMovingBlock(), (pose, builder) -> {
                addVertex(builder, pose, 0.2f, 1, 0.8f, sprite.getU(textureOffset), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f + filledAmount, 1, 0.8f, sprite.getU1(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f + filledAmount, 1, 0.2f, sprite.getU1(), sprite.getV0(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f, 1, 0.2f, sprite.getU(textureOffset), sprite.getV0(), color, state.lightCoords);
            });

            matrix.popPose();
            matrix.pushPose();

            matrix.translate(-0.2, 0.55, 1);
            matrix.rotateDegrees(Axis.ZP, 270);
            matrix.rotateDegrees(Axis.YP, 180);

            // east
            submitNodeCollector.submitCustomGeometry(matrix, RenderTypes.solidMovingBlock(), (pose, builder) -> {
                addVertex(builder, pose, 0.2f, 1, 0.8f, sprite.getU(textureOffset), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f + filledAmount, 1, 0.8f, sprite.getU1(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f + filledAmount, 1, 0.2f, sprite.getU1(), sprite.getV0(), color, state.lightCoords);
                addVertex(builder, pose, 0.2f, 1, 0.2f, sprite.getU(textureOffset), sprite.getV0(), color, state.lightCoords);
            });

            matrix.popPose();
            matrix.pushPose();

            matrix.translate(1, 0.55, -0.2);
            matrix.rotateDegrees(Axis.XP, 90);
            matrix.rotateDegrees(Axis.YP, 180);

            // south
            submitNodeCollector.submitCustomGeometry(matrix, RenderTypes.solidMovingBlock(), (pose, builder) -> {
                addVertex(builder, pose, 0.2f, 1, 0.2f + filledAmount, sprite.getU0(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 1, 0.2f + filledAmount, sprite.getU1(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 1, 0.2f, sprite.getU1(), sprite.getV(textureOffset), color, state.lightCoords);
                addVertex(builder, pose, 0.2f, 1, 0.2f, sprite.getU0(), sprite.getV(textureOffset), color, state.lightCoords);
            });

            matrix.popPose();
            matrix.pushPose();

            matrix.translate(0, 0.55, 1.2);
            matrix.rotateDegrees(Axis.XP, 270);

            // north
            submitNodeCollector.submitCustomGeometry(matrix, RenderTypes.solidMovingBlock(), (pose, builder) -> {
                addVertex(builder, pose, 0.2f, 1, 0.2f + filledAmount, sprite.getU0(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 1, 0.2f + filledAmount, sprite.getU1(), sprite.getV1(), color, state.lightCoords);
                addVertex(builder, pose, 0.8f, 1, 0.2f, sprite.getU1(), sprite.getV(textureOffset), color, state.lightCoords);
                addVertex(builder, pose, 0.2f, 1, 0.2f, sprite.getU0(), sprite.getV(textureOffset), color, state.lightCoords);
            });

            matrix.popPose();
        }
    }

    private static void addVertex(VertexConsumer renderer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int color, int lightCoords) {
        renderer.addVertex(pose, x, y, z)
                .setColor(color)
                .setUv(u, v)
                .setLight(lightCoords)
                .setNormal(1, 0, 0);
    }
}

