package com.ashfall.space.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import com.ashfall.space.AshfallSpace;
import com.ashfall.space.entity.RocketEntity;

public class RocketRenderer extends EntityRenderer<RocketEntity, RocketRenderer.State> {
    public static class State extends EntityRenderState {
        float yRot;
        /** How hard the hull shakes, 0 to 1. */
        float shake;
        float hurt;
        int hurtDir;
    }

    private final RocketMesh mesh;
    private final RenderType renderType = RenderTypes.entityCutoutCull(AshfallSpace.id("textures/entity/rocket_t1.png"));

    public RocketRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.mesh = RocketMesh.load(context.getResourceManager(), AshfallSpace.id("rocket_meshes/rocket_t1.json"));
        this.shadowRadius = 1.4F;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(RocketEntity rocket, State state, float partialTicks) {
        super.extractRenderState(rocket, state, partialTicks);
        state.yRot = rocket.getYRot(partialTicks);
        state.hurt = Math.max(0, rocket.getHurtTime() - partialTicks);
        state.hurtDir = rocket.getHurtDir();
        state.shake = !rocket.enginesOn() ? 0 : rocket.phase() == RocketEntity.Phase.ASCENT ? Math.max(0.25F, 1 - rocket.timer() / 120F) : 0.45F;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        if (state.shake > 0) {
            poseStack.translate(Mth.sin(state.ageInTicks * 2.9F) * 0.02F * state.shake, 0, Mth.cos(state.ageInTicks * 3.7F) * 0.02F * state.shake);
        }
        poseStack.rotateDegrees(Axis.YP, -state.yRot);
        if (state.hurt > 0) {
            poseStack.rotateDegrees(Axis.ZP, Mth.sin(state.hurt) * state.hurt * 0.25F * state.hurtDir);
        }
        int light = state.lightCoords;
        collector.submitCustomGeometry(poseStack, this.renderType, (pose, buffer) -> this.mesh.draw(pose, buffer, light, OverlayTexture.NO_OVERLAY));
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    /** The fins stand out of the collision box, the antenna above it. */
    @Override
    protected AABB getBoundingBoxForCulling(RocketEntity rocket, float partialTicks) {
        return super.getBoundingBoxForCulling(rocket, partialTicks).inflate(1, 1, 1);
    }
}
