package com.ashfall.core.client.render;

import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.datacenter.RackModuleType;
import com.ashfall.core.datacenter.RackUI;
import com.ashfall.core.datacenter.ServerRackMachine;

import com.gregtechceu.gtceu.client.renderer.machine.DynamicRender;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderManager;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderType;

import net.minecraft.client.Minecraft;
import net.minecraft.util.LightCoordsUtil;
import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import org.joml.Matrix4f;

/**
 * The modules of a server rack ({@link ServerRackMachine}), drawn in the bays behind the rack's open front: each a flat
 * box with its face texture ({@code textures/entity/rack/<module>.png}) and a status light, resting just inside the
 * front plane. A module that was just installed slides in from the front (14 ticks); a switched-off one is dimmed. The blocks' own model (rails, plates, backplate) is a normal block model.
 * <p>
 * Light: the rack block is a solid cube, so the light at its own position is (near) zero and the modules inside looked black.
 * They are lit with the light of the air in front of the rack instead, exactly as bright as the room (so as dark as the night
 * and the cave around it); only the status lights shine on their own. The module the player's crosshair is on gets a thin,
 * nearly transparent grey outline.
 */
public class ServerRackRender extends DynamicRender<ServerRackMachine, ServerRackRender> {

    public static final MapCodec<ServerRackRender> CODEC = MapCodec.unit(ServerRackRender::new);
    public static final DynamicRenderType<ServerRackMachine, ServerRackRender> TYPE = new DynamicRenderType<>(CODEC);

    /** Where a module rests: its front this far behind the rack's front plane, and how deep it is (blocks). */
    private static final float REST = 0.1875F, DEPTH = 0.28F;
    /** Half the width of a module, the margin at the top and bottom of the rack (blocks). */
    private static final float HALF_WIDTH = 0.4375F, MARGIN = 0.0625F;
    /** The outline of the module under the crosshair: grey, mostly see-through. */
    private static final float OUTLINE = 0.82F, OUTLINE_ALPHA = 0.38F;

    public ServerRackRender() {}

    /** Typed as GT's base class, so common code that builds a model never loads this client class. */
    public static DynamicRender<?, ?> create() {
        return new ServerRackRender();
    }

    /** Client, before the models are built (mod construction). */
    public static void register() {
        DynamicRenderManager.register(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "server_rack"), TYPE);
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
        return Vec3.atCenterOf(rack.getBlockPos()).closerThan(cameraPos, getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(ServerRackMachine rack) {
        return new AABB(rack.getBlockPos()).inflate(1.2);
    }

    @Override
    public void render(ServerRackMachine rack, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        Level level = rack.getLevel();
        if (level == null) return;
        long now = level.getGameTime();
        rack.observe(now);
        // the middle of a tall rack: a brace across the gap between the two halves' bays
        if (rack.stack() != ServerRackMachine.Stack.SINGLE) drawBrace(rack, poseStack, buffer, packedLight);
        boolean any = false;
        for (int i = 0; i < rack.slots; i++) any |= rack.moduleAt(i) != null;
        if (!any) return;

        Direction facing = rack.getFrontFacing();
        float height = 1F;
        float bay = (height - 2 * MARGIN) / rack.slots;

        poseStack.pushPose();
        poseStack.translate(0.5, 0, 0.5);
        poseStack.rotateDegrees(Axis.YP, 180F - facing.toYRot());
        Matrix4f mat = new Matrix4f(poseStack.last().pose());
        PoseStack.Pose normal = poseStack.last().copy();
        VertexConsumer solid = buffer.getBuffer(RenderTypes.entityCutout(AshfallRenderTypes.WHITE));
        int light = moduleLight(level, rack.getBlockPos().relative(facing), packedLight);
        int hover = hoveredBay(rack);

        for (int i = 0; i < rack.slots; i++) {
            RackModuleType type = rack.moduleAt(i);
            if (type == null) continue;
            float top = height - MARGIN - i * bay - 0.012F;
            float bottom = top - bay + 0.024F;
            float t = rack.slideProgress(i, now, partialTick);
            float eased = 1F - (1F - t) * (1F - t);
            float zFront = -0.5F + REST - (1F - eased) * 0.9F;
            float zBack = zFront + DEPTH;
            float shade = !rack.isEnabled(i) ? 0.45F : !rack.hasPower() ? 0.7F : 0.9F;
            float red = shade, other = shade;

            // the face
            VertexConsumer face = buffer.getBuffer(RenderTypes.entityCutout(RackUI.moduleTexture(type)));
            quad(face, mat, normal, light, red, other, other,
                    HALF_WIDTH, bottom, zFront, -HALF_WIDTH, bottom, zFront, -HALF_WIDTH, top, zFront,
                    HALF_WIDTH, top, zFront, 0, 1, 0, true);
            // the body: top, bottom and the two sides in dark metal
            float c = 0.3F * shade;
            quad(solid, mat, normal, light, c, c, c, -HALF_WIDTH, top, zFront, HALF_WIDTH, top, zFront,
                    HALF_WIDTH, top, zBack, -HALF_WIDTH, top, zBack, 0, 1, 0, false);
            quad(solid, mat, normal, light, c, c, c, HALF_WIDTH, bottom, zFront, -HALF_WIDTH, bottom, zFront,
                    -HALF_WIDTH, bottom, zBack, HALF_WIDTH, bottom, zBack, 0, -1, 0, false);
            quad(solid, mat, normal, light, c, c, c, HALF_WIDTH, top, zFront, HALF_WIDTH, bottom, zFront,
                    HALF_WIDTH, bottom, zBack, HALF_WIDTH, top, zBack, 1, 0, 0, false);
            quad(solid, mat, normal, light, c, c, c, -HALF_WIDTH, bottom, zFront, -HALF_WIDTH, top, zFront,
                    -HALF_WIDTH, top, zBack, -HALF_WIDTH, bottom, zBack, -1, 0, 0, false);
            // the status light at the right end of the face (full bright): green running, amber switched on but no power
            // (or too hot), red switched off; above and below it two more lights wander between off, on and standby colours
            if (t >= 1F) {
                // in the free strip right of the face's artwork (texture pixels 90 to 93 of 96), clear of its logos and panels
                float led = 3F * 2F * HALF_WIDTH / 96F;
                float lx = HALF_WIDTH - 93F * 2F * HALF_WIDTH / 96F;
                float ly = bottom + bay * 0.5F + 0.006F - led / 2F;
                boolean on = rack.isRunning(i);
                boolean waiting = !on && rack.isEnabled(i);
                led(solid, mat, normal, lx, ly, zFront - 0.002F, led, on ? 0.2F : 0.9F, on ? 1F : waiting ? 0.6F : 0.15F, 0.2F);
                for (int k = 1; k <= 2; k++) {
                    float[] lc = on ? wanderingLight(rack.getBlockPos().asLong(), i, k, now) : new float[] { 0.08F, 0.08F, 0.09F };
                    float off = (k == 1 ? 1 : -1) * bay * 0.215F;
                    led(solid, mat, normal, lx, ly + off, zFront - 0.002F, led, lc[0], lc[1], lc[2]);
                }
            }
            if (type == RackModuleType.STORAGE && t >= 0.6F) {
                drawCells(rack, i, buffer, mat, normal, light, bottom, top, zFront - 0.003F, shade, now);
            }
            if (i == hover) {
                outline(buffer.getBuffer(RenderTypes.lines()), mat, normal, -HALF_WIDTH - 0.008F, bottom - 0.008F, zFront - 0.008F,
                        HALF_WIDTH + 0.008F, top + 0.008F, zBack);
            }
        }
        poseStack.popPose();
    }

    /**
     * The brace in the middle of a tall rack: a dark metal bar across the margin at the top of the lower half and at the bottom of
     * the upper half (together one bar over the joint), with a light edge and a bolt at each end. Drawn by both halves.
     */
    private static void drawBrace(ServerRackMachine rack, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        Direction facing = rack.getFrontFacing();
        boolean lower = rack.stack() == ServerRackMachine.Stack.LOWER;
        float yTop = lower ? 1F : MARGIN + 0.012F, yBottom = lower ? 1F - MARGIN - 0.012F : 0F;
        float zFront = -0.5F + REST - 0.004F, zBack = zFront + DEPTH;
        poseStack.pushPose();
        poseStack.translate(0.5, 0, 0.5);
        poseStack.rotateDegrees(Axis.YP, 180F - facing.toYRot());
        Matrix4f mat = new Matrix4f(poseStack.last().pose());
        PoseStack.Pose normal = poseStack.last().copy();
        VertexConsumer solid = buffer.getBuffer(RenderTypes.entityCutout(AshfallRenderTypes.WHITE));
        int light = moduleLight(rack.getLevel(), rack.getBlockPos().relative(facing), packedLight);
        float w = HALF_WIDTH + 0.02F;
        // the face
        quad(solid, mat, normal, light, 0.24F, 0.25F, 0.28F, w, yBottom, zFront, -w, yBottom, zFront, -w, yTop, zFront,
                w, yTop, zFront, 0, 0, -1, false);
        // a light edge along the joint side and a darker one on the other
        float edge = 0.012F;
        float lightY = lower ? yTop - edge : yBottom;
        quad(solid, mat, normal, light, 0.5F, 0.52F, 0.56F, w, lightY, zFront - 0.001F, -w, lightY, zFront - 0.001F, -w,
                lightY + edge, zFront - 0.001F, w, lightY + edge, zFront - 0.001F, 0, 0, -1, false);
        // the top and the bottom of the bar
        float c = 0.3F;
        quad(solid, mat, normal, light, c, c, c, -w, yTop, zFront, w, yTop, zFront, w, yTop, zBack, -w, yTop, zBack, 0, 1, 0,
                false);
        quad(solid, mat, normal, light, c, c, c, w, yBottom, zFront, -w, yBottom, zFront, -w, yBottom, zBack, w, yBottom,
                zBack, 0, -1, 0, false);
        // a bolt at each end
        float bolt = 0.03F, by = (yTop + yBottom) / 2F - bolt / 2F;
        for (float bx : new float[] { -HALF_WIDTH + 0.02F, HALF_WIDTH - 0.02F - bolt }) {
            quad(solid, mat, normal, light, 0.62F, 0.64F, 0.68F, bx + bolt, by, zFront - 0.002F, bx, by, zFront - 0.002F, bx,
                    by + bolt, zFront - 0.002F, bx + bolt, by + bolt, zFront - 0.002F, 0, 0, -1, false);
        }
        poseStack.popPose();
    }

    /** A small light square (full bright). */
    private static void led(VertexConsumer solid, Matrix4f mat, PoseStack.Pose normal, float x, float y, float z, float size,
                            float r, float g, float b) {
        quad(solid, mat, normal, 0xF000F0, r, g, b, x + size, y, z, x, y, z, x, y + size, z, x + size, y + size, z, 0, 0, -1,
                false);
    }

    /**
     * The colour of a wandering status light at a game time: off, on (green), standby (amber, or blue) in turn, each held for
     * its own while (about 1 to 5 seconds), the way the lights of a real rack come and go. The same for every frame and every
     * player, from the rack's position only.
     */
    private static float[] wanderingLight(long pos, int bay, int light, long now) {
        int h = mix(pos * 31 + bay * 7 + light);
        int period = 20 + (h >>> 8) % 100;
        long step = (now + (h & 0xFF)) / period;
        int roll = Math.floorMod(mix(h * 31L + step), 100);
        if (roll < 40) return new float[] { 0.2F, 1F, 0.3F };
        if (roll < 60) return new float[] { 1F, 0.65F, 0.1F };
        if (roll < 72) return new float[] { 0.25F, 0.6F, 1F };
        return new float[] { 0.07F, 0.07F, 0.08F };
    }

    private static int mix(long v) {
        v ^= v >>> 33;
        v *= 0xff51afd7ed558ccdL;
        v ^= v >>> 33;
        v *= 0xc4ceb9fe1a85ec53L;
        v ^= v >>> 33;
        return (int) v;
    }

    /**
     * The cells of a Storage Bay, slid into the ten upright slots of the face (see tools/textures/datacenter.py), each cell a
     * vertical bar in the colour of its item with a glowing status light below it (green empty, blue in use, amber all types
     * used, red full: {@link CellLeds}). Slot k is the k-th from the left.
     */
    private static void drawCells(ServerRackMachine rack, int bayIndex, MultiBufferSource buffer, Matrix4f mat, PoseStack.Pose normal,
                                  int light, float bottom, float top, float z, float shade, long now) {
        Level level = rack.getLevel();
        VertexConsumer solid = buffer.getBuffer(RenderTypes.entityCutout(AshfallRenderTypes.WHITE));
        float h = top - bottom;
        float pxX = 2F * HALF_WIDTH / 96F, pxY = h / 32F;
        for (int k = 0; k < RackModuleType.CELL_SLOTS; k++) {
            int at = bayIndex * RackModuleType.CELL_SLOTS + k;
            ItemStack stack = rack.cells.getStackInSlot(at);
            if (stack.isEmpty()) continue;
            // texture pixels of the face: slot k is 5 wide from x = 8 + 7k, from y = 6 to 24, its light below it (x runs the
            // other way on the quad)
            float px0 = 8F + 7F * k;
            float xl = HALF_WIDTH - (px0 + 0.5F) * pxX, xr = HALF_WIDTH - (px0 + 4.5F) * pxX;
            float yt = top - 6.5F * pxY, yb = top - 24.5F * pxY;
            float[] rgb = cellColor(stack, level);
            float c = shade;
            // the bar fills the slot
            quad(solid, mat, normal, light, rgb[0] * c, rgb[1] * c, rgb[2] * c, xl, yb, z, xr, yb, z, xr, yt, z, xl, yt, z, 0, 0,
                    -1, false);
            // the light: a small glowing square below the slot
            float[] led = CellLeds.color(rack.getBlockPos().asLong(), at, stack, now);
            float lx = HALF_WIDTH - (px0 + 1F) * pxX, lw = 3F * pxX;
            float ly = top - 29F * pxY, lh = 3F * pxY;
            quad(solid, mat, normal, 0xF000F0, led[0], led[1], led[2], lx, ly, z - 0.001F, lx - lw, ly, z - 0.001F, lx - lw,
                    ly + lh, z - 0.001F, lx, ly + lh, z - 0.001F, 0, 0, -1, false);
        }
    }

    private static final java.util.Map<net.minecraft.world.item.Item, float[]> CELL_COLORS = new java.util.HashMap<>();

    /** The colour of a cell's bar: the saturated average of its item's icon (the tier colour), cached for each item. */
    private static float[] cellColor(ItemStack stack, Level level) {
        return CELL_COLORS.computeIfAbsent(stack.getItem(), item -> {
            try {
                ItemStackRenderState look = new ItemStackRenderState();
                Minecraft.getInstance().getItemModelResolver().updateForTopItem(look, stack, ItemDisplayContext.GUI, level, null, 0);
                var icon = look.pickParticleMaterial(level.getRandom());
                if (icon == null) return new float[] { 0.55F, 0.66F, 0.82F };
                var image = icon.sprite().contents().getOriginalImage();
                double r = 0, g = 0, b = 0, weight = 0;
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int argb = image.getPixel(x, y);
                        if (((argb >>> 24) & 0xFF) < 128) continue;
                        double pr = ((argb >> 16) & 0xFF) / 255.0, pg = ((argb >> 8) & 0xFF) / 255.0, pb = (argb & 0xFF) / 255.0;
                        double sat = Math.max(pr, Math.max(pg, pb)) - Math.min(pr, Math.min(pg, pb));
                        double w = 0.05 + sat * sat;
                        r += pr * w;
                        g += pg * w;
                        b += pb * w;
                        weight += w;
                    }
                }
                if (weight > 0) return new float[] { (float) (r / weight), (float) (g / weight), (float) (b / weight) };
            } catch (RuntimeException | LinkageError e) {
                // no pixels to read: the drive's own grey-blue below
            }
            return new float[] { 0.55F, 0.66F, 0.82F };
        });
    }

    /** The light a module is drawn with: the brighter of the rack's own and the air in front of it. */
    private static int moduleLight(Level level, BlockPos front, int own) {
        int outside = LightCoordsUtil.getLightCoords(level, front);
        int block = Math.max(LightCoordsUtil.block(own), LightCoordsUtil.block(outside));
        int sky = Math.max(LightCoordsUtil.sky(own), LightCoordsUtil.sky(outside));
        return LightCoordsUtil.pack(block, sky);
    }

    /** The bay with a module that the player's crosshair is on, -1 for none. */
    private static int hoveredBay(ServerRackMachine rack) {
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK ||
                !hit.getBlockPos().equals(rack.getBlockPos())) {
            return -1;
        }
        int slot = rack.slotAt(hit);
        return slot >= 0 && rack.moduleAt(slot) != null ? slot : -1;
    }

    /** The twelve edges of a box. */
    private static void outline(VertexConsumer lines, Matrix4f mat, PoseStack.Pose normal, float x0, float y0, float z0, float x1,
                                float y1, float z1) {
        for (int i = 0; i < 4; i++) {
            float a = (i & 1) == 0 ? 0 : 1, b = (i & 2) == 0 ? 0 : 1;
            float xa = a == 0 ? x0 : x1, ya = a == 0 ? y0 : y1, yb = b == 0 ? y0 : y1, zb = b == 0 ? z0 : z1;
            line(lines, mat, normal, x0, ya, zb, x1, ya, zb, 1, 0, 0);
            line(lines, mat, normal, xa, y0, zb, xa, y1, zb, 0, 1, 0);
            line(lines, mat, normal, xa, yb, z0, xa, yb, z1, 0, 0, 1);
        }
    }

    private static void line(VertexConsumer lines, Matrix4f mat, PoseStack.Pose normal, float x0, float y0, float z0, float x1,
                             float y1, float z1, float nx, float ny, float nz) {
        lines.addVertex(mat, x0, y0, z0).setColor(OUTLINE, OUTLINE, OUTLINE, OUTLINE_ALPHA).setNormal(normal, nx, ny, nz)
                .setLineWidth(2F);
        lines.addVertex(mat, x1, y1, z1).setColor(OUTLINE, OUTLINE, OUTLINE, OUTLINE_ALPHA).setNormal(normal, nx, ny, nz)
                .setLineWidth(2F);
    }

    /** One quad, corners in the order seen from the front; {@code textured} spans the texture over it. */
    private static void quad(VertexConsumer c, Matrix4f mat, PoseStack.Pose normal, int light, float r, float g, float b,
                             float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float nx, float ny, float nz, boolean textured) {
        float u0 = 0F, u1 = textured ? 1F : 0.5F, v0 = 0F, v1 = textured ? 1F : 0.5F;
        vertex(c, mat, normal, light, r, g, b, x0, y0, z0, u0, v1, nx, ny, nz);
        vertex(c, mat, normal, light, r, g, b, x1, y1, z1, u1, v1, nx, ny, nz);
        vertex(c, mat, normal, light, r, g, b, x2, y2, z2, u1, v0, nx, ny, nz);
        vertex(c, mat, normal, light, r, g, b, x3, y3, z3, u0, v0, nx, ny, nz);
    }

    private static void vertex(VertexConsumer c, Matrix4f mat, PoseStack.Pose normal, int light, float r, float g, float b,
                               float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        c.addVertex(mat, x, y, z).setColor(Math.clamp(r, 0F, 1F), Math.clamp(g, 0F, 1F), Math.clamp(b, 0F, 1F), 1F).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(normal, nx, ny, nz);
    }
}
