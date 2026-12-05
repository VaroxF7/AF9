package com.af9.core.client.render;

import com.af9.core.AF9Core;
import com.af9.core.datacenter.RackModuleType;
import com.af9.core.datacenter.RackUI;
import com.af9.core.datacenter.ServerRackMachine;

import com.gregtechceu.gtceu.client.renderer.machine.DynamicRender;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderManager;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderType;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The modules of a server rack ({@link ServerRackMachine}), drawn in the bays behind the rack's open front: each a flat
 * box with its face texture ({@code textures/entity/rack/<module>.png}) and a status light, resting just inside the
 * front plane. A module that was just installed slides in from the front (14 ticks); a switched-off one is dimmed, an
 * overheated rack blinks red. The blocks' own model (rails, plates, backplate) is a normal block model.
 */
@SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
public class ServerRackRender extends DynamicRender<ServerRackMachine, ServerRackRender> {

    public static final Codec<ServerRackRender> CODEC = Codec.unit(ServerRackRender::new);
    public static final DynamicRenderType<ServerRackMachine, ServerRackRender> TYPE = new DynamicRenderType<>(CODEC);

    /** Where a module rests: its front this far behind the rack's front plane, and how deep it is (blocks). */
    private static final float REST = 0.1875F, DEPTH = 0.28F;
    /** Half the width of a module, the margin at the top and bottom of the rack (blocks). */
    private static final float HALF_WIDTH = 0.4375F, MARGIN = 0.0625F;

    public ServerRackRender() {}

    /** Typed as GT's base class, so common code that builds a model never loads this client class. */
    public static DynamicRender<?, ?> create() {
        return new ServerRackRender();
    }

    /** Client, before the models are built (mod construction). */
    public static void register() {
        DynamicRenderManager.register(new ResourceLocation(AF9Core.MOD_ID, "server_rack"), TYPE);
    }

    @Override
    public DynamicRenderType<ServerRackMachine, ServerRackRender> getType() {
        return TYPE;
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public boolean shouldRender(ServerRackMachine rack, Vec3 cameraPos) {
        return Vec3.atCenterOf(rack.getPos()).closerThan(cameraPos, getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(ServerRackMachine rack) {
        return new AABB(rack.getPos()).expandTowards(0, rack.height() - 1, 0).inflate(1.2);
    }

    @Override
    public void render(ServerRackMachine rack, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        Level level = rack.getLevel();
        if (level == null) return;
        long now = level.getGameTime();
        rack.observe(now);
        boolean any = false;
        for (int i = 0; i < rack.slots; i++) any |= rack.moduleAt(i) != null;
        if (!any) return;

        Direction facing = rack.getFrontFacing();
        float height = rack.height();
        float bay = (height - 2 * MARGIN) / rack.slots;
        boolean blink = rack.isOverheated() && (now / 6) % 2 == 0;

        poseStack.pushPose();
        poseStack.translate(0.5, 0, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(180F - facing.toYRot()));
        Matrix4f mat = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        VertexConsumer solid = buffer.getBuffer(RenderType.entityCutoutNoCull(AF9RenderTypes.WHITE));

        for (int i = 0; i < rack.slots; i++) {
            RackModuleType type = rack.moduleAt(i);
            if (type == null) continue;
            float top = height - MARGIN - i * bay - 0.012F;
            float bottom = top - bay + 0.024F;
            float t = rack.slideProgress(i, now, partialTick);
            float eased = 1F - (1F - t) * (1F - t);
            float zFront = -0.5F + REST - (1F - eased) * 0.9F;
            float zBack = zFront + DEPTH;
            float shade = !rack.isEnabled(i) ? 0.45F : 1F;
            float red = blink ? 1F : shade, other = blink ? 0.45F : shade;

            // the face
            VertexConsumer face = buffer.getBuffer(RenderType.entityCutoutNoCull(RackUI.moduleTexture(type)));
            quad(face, mat, normal, packedLight, red, other, other,
                    HALF_WIDTH, bottom, zFront, -HALF_WIDTH, bottom, zFront, -HALF_WIDTH, top, zFront,
                    HALF_WIDTH, top, zFront, 0, 0, -1, true);
            // the body: top, bottom and the two sides in dark metal
            float c = 0.16F * shade;
            quad(solid, mat, normal, packedLight, c, c, c, -HALF_WIDTH, top, zFront, HALF_WIDTH, top, zFront,
                    HALF_WIDTH, top, zBack, -HALF_WIDTH, top, zBack, 0, 1, 0, false);
            quad(solid, mat, normal, packedLight, c, c, c, HALF_WIDTH, bottom, zFront, -HALF_WIDTH, bottom, zFront,
                    -HALF_WIDTH, bottom, zBack, HALF_WIDTH, bottom, zBack, 0, -1, 0, false);
            quad(solid, mat, normal, packedLight, c, c, c, HALF_WIDTH, top, zFront, HALF_WIDTH, bottom, zFront,
                    HALF_WIDTH, bottom, zBack, HALF_WIDTH, top, zBack, 1, 0, 0, false);
            quad(solid, mat, normal, packedLight, c, c, c, -HALF_WIDTH, bottom, zFront, -HALF_WIDTH, top, zFront,
                    -HALF_WIDTH, top, zBack, -HALF_WIDTH, bottom, zBack, -1, 0, 0, false);
            // the status light at the right end of the face (full bright): green running, red switched off
            if (t >= 1F) {
                float led = Math.min(0.045F, bay * 0.22F);
                float lx = -HALF_WIDTH + 0.05F;
                float ly = bottom + bay * 0.5F - led / 2F;
                boolean on = rack.isRunning(i);
                quad(solid, mat, normal, 0xF000F0, on ? 0.2F : 0.9F, on ? 1F : 0.15F, 0.2F, lx + led, ly, zFront - 0.002F,
                        lx, ly, zFront - 0.002F, lx, ly + led, zFront - 0.002F, lx + led, ly + led, zFront - 0.002F, 0,
                        0, -1, false);
            }
        }
        poseStack.popPose();
    }

    /** One quad, corners in the order seen from the front; {@code textured} spans the texture over it. */
    private static void quad(VertexConsumer c, Matrix4f mat, Matrix3f normal, int light, float r, float g, float b,
                             float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float nx, float ny, float nz, boolean textured) {
        float u0 = 0F, u1 = textured ? 1F : 0.5F, v0 = 0F, v1 = textured ? 1F : 0.5F;
        vertex(c, mat, normal, light, r, g, b, x0, y0, z0, u0, v1, nx, ny, nz);
        vertex(c, mat, normal, light, r, g, b, x1, y1, z1, u1, v1, nx, ny, nz);
        vertex(c, mat, normal, light, r, g, b, x2, y2, z2, u1, v0, nx, ny, nz);
        vertex(c, mat, normal, light, r, g, b, x3, y3, z3, u0, v0, nx, ny, nz);
    }

    private static void vertex(VertexConsumer c, Matrix4f mat, Matrix3f normal, int light, float r, float g, float b,
                               float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        c.vertex(mat, x, y, z).color(Mth.clamp(r, 0F, 1F), Mth.clamp(g, 0F, 1F), Mth.clamp(b, 0F, 1F), 1F).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normal, nx, ny, nz).endVertex();
    }
}
