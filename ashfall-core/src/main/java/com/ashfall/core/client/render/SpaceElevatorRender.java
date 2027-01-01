package com.ashfall.core.client.render;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.elevator.ISpaceElevatorMachine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRender;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderManager;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The upper part of the Space Elevator, drawn while the structure is formed:
 * <ul>
 * <li>the <b>cable</b>: a hologram helix round the shaft's axis (from the floor of the tower's shaft
 * ({@link #CABLE_BELOW} blocks under the Space Elevator Cable block) {@link #CABLE_HEIGHT} blocks up, far past the
 * world's top), scrolling upward forever in nearly transparent additive light, with travelling
 * scanline gaps and a faint projector beam up its middle;</li>
 * <li>the <b>climber</b>: a wheel round the cable with a hub and four spokes, a white pod on the end of three of them and a
 * rack of six blue tanks on the fourth. It rests {@link #CLIMBER_REST} blocks above the cable block and rides the cable
 * as the machine says ({@link ISpaceElevatorMachine#climberHeight}, {@link ISpaceElevatorMachine#climberTurn}).</li>
 * </ul>
 * The climber is drawn at full brightness; its colours are cells of a 4 x 4 palette texture
 * ({@link #TEXTURE}).
 * <p>
 * Placed relative to the controller: the cable block is {@code up} blocks above it and {@code back} behind it (so the model
 * turns with the controller's facing). Model side: {@link com.ashfall.core.machine.AshfallMachineModels#workableCasingWithSpaceElevator}.
 */
public class SpaceElevatorRender extends DynamicRender<ISpaceElevatorMachine, SpaceElevatorRender> {

    // spotless:off
    public static final MapCodec<SpaceElevatorRender> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.FLOAT.fieldOf("up").forGetter(render -> render.up),
            Codec.FLOAT.fieldOf("back").forGetter(render -> render.back)
    ).apply(instance, SpaceElevatorRender::new));
    // spotless:on
    public static final DynamicRenderType<ISpaceElevatorMachine, SpaceElevatorRender> TYPE = new DynamicRenderType<>(
            CODEC);

    /** The climber's palette: a 4 x 4 grid of 4-pixel cells, left to right and top to bottom (assets/ashfall/textures/entity). */
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID,
            "textures/entity/space_elevator.png");
    private static final int DARK = 0, LIGHT_STEEL = 2, WHITE = 3, TANK = 4, TANK_DARK = 5, GOLD = 7, BLACK = 8, CAP = 9,
            NOZZLE = 10;
    private static final int FULL_BRIGHT = 0xF000F0;

    /** GTNH's numbers: the cable starts this far under its block (the shaft's floor) and is this long. */
    public static final float CABLE_BELOW = 23F, CABLE_HEIGHT = 512F;
    /**
     * GTNH's numbers: the climber rests this far above the cable block; where that would be under y {@link #CLIMBER_FLOOR}
     * (a cable block lower than 50), it rests {@link #CLIMBER_REST_LOW} above it instead.
     */
    public static final float CLIMBER_REST = 50F, CLIMBER_REST_LOW = 100F, CLIMBER_FLOOR = 100F;

    /**
     * The hologram helix: a single spiral strand round the shaft's axis plus the faint projector
     * beam up its middle, scrolling upward forever. Nearly transparent additive light (a hologram,
     * not a rope): alpha pulses gently and travelling scanline gaps run up it with the scroll.
     */
    private static final float HELIX_RADIUS = 0.6F, HELIX_WIDTH = 0.35F;
    /** Blocks of height per full turn of the helix. */
    private static final float HELIX_PITCH = 6F;
    /** Seconds per full upward scroll cycle of the hologram. */
    private static final float HELIX_PERIOD = 8F;
    /** Height of one ribbon segment; a soft scanline dip every this many blocks of height. */
    private static final float HELIX_STEP = 0.25F, SCANLINE_EVERY = 8F;
    /** Base alpha of the strand (0-1); the beam up the middle is half of it. */
    private static final float HELIX_ALPHA = 0.30F;

    private final float up;
    private final float back;

    public SpaceElevatorRender(float up, float back) {
        this.up = up;
        this.back = back;
    }

    /** Typed as GT's base class, so common code that builds a model never loads this client class. */
    public static DynamicRender<?, ?> create(float up, float back) {
        return new SpaceElevatorRender(up, back);
    }

    /** Client, before the models are built (mod construction). */
    public static void register() {
        DynamicRenderManager.register(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "space_elevator"), TYPE);
    }

    @Override
    public DynamicRenderType<ISpaceElevatorMachine, SpaceElevatorRender> getType() {
        return TYPE;
    }

    @Override
    public int getViewDistance() {
        return 288;
    }

    /** The middle of the cable block, relative to the controller's position. */
    private Vector3f centre(MetaMachine self) {
        boolean flipped = self instanceof MultiblockControllerMachine controller && controller.isFlipped();
        Direction upDir = RelativeDirection.UP.getRelativeFacing(self.getFrontFacing(), self.getUpwardsFacing(), flipped);
        Direction backDir = RelativeDirection.BACK.getRelativeFacing(self.getFrontFacing(), self.getUpwardsFacing(), flipped);
        return new Vector3f(0.5F + upDir.getStepX() * up + backDir.getStepX() * back,
                0.5F + upDir.getStepY() * up + backDir.getStepY() * back,
                0.5F + upDir.getStepZ() * up + backDir.getStepZ() * back);
    }

    /** By the distance to the cable, level: it is seen from far below and from far above. */
    @Override
    public boolean shouldRender(ISpaceElevatorMachine machine, Vec3 cameraPos) {
        if (!machine.isElevatorFormed()) return false;
        BlockPos pos = machine.self().getBlockPos();
        Vector3f c = centre(machine.self());
        double dx = pos.getX() + c.x - cameraPos.x, dz = pos.getZ() + c.z - cameraPos.z;
        return dx * dx + dz * dz < (double) getViewDistance() * getViewDistance();
    }

    /**
     * Drawn whether or not the controller's own chunk section is on the screen. A block entity is otherwise only drawn
     * with its section, and the cable and the climber stand far above the controller: looking up at them, the
     * controller is out of view and they would be gone.
     */
    @Override
    public boolean shouldRenderOffScreen(ISpaceElevatorMachine machine) {
        return true;
    }

    /** The cable and the climber's whole way: what the frustum check asks, instead of the controller's own box. */
    @Override
    public AABB getRenderBoundingBox(ISpaceElevatorMachine machine) {
        BlockPos pos = machine.self().getBlockPos();
        Vector3f c = centre(machine.self());
        double x = pos.getX() + c.x, y = pos.getY() + c.y, z = pos.getZ() + c.z;
        return new AABB(pos).minmax(new AABB(x - 14, y - CABLE_BELOW - 1, z - 14, x + 14, y + CABLE_HEIGHT, z + 14));
    }

    @Override
    public void render(ISpaceElevatorMachine machine, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        if (!machine.isElevatorFormed()) return;
        MetaMachine self = machine.self();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockPos pos = self.getBlockPos();
        Vector3f c = centre(self);
        // the cable block: its level in the world, for the climber's rest height
        int cableY = pos.getY() + Mth.floor(c.y);

        poseStack.pushPose();
        poseStack.translate(c.x, c.y, c.z);
        float time = (level.getGameTime() + partialTick) / 20F;
        hologram(poseStack, buffer, time);

        float rest = cableY + CLIMBER_REST < CLIMBER_FLOOR ? CLIMBER_REST_LOW : CLIMBER_REST;
        poseStack.pushPose();
        poseStack.translate(0, rest + machine.climberHeight(partialTick), 0);
        poseStack.rotateDegrees(Axis.YP, machine.climberTurn(partialTick));
        climber(new Shapes(poseStack), buffer.getBuffer(RenderTypes.entityCutout(TEXTURE)), poseStack);
        poseStack.popPose();
        poseStack.popPose();
    }

    //////////////////////////////////////
    // ******* The hologram *********//
    //////////////////////////////////////

    /**
     * The cable as a hologram: one spiral strand round the shaft's axis plus the faint projector
     * beam up its middle, scrolling upward forever. Nearly transparent additive light: the strand
     * pulses gently and travelling scanline gaps run up it with the scroll; both ends fade out.
     *
     * @param time seconds of world time, for the scroll
     */
    private static void hologram(PoseStack poseStack, MultiBufferSource buffer, float time) {
        if (IrisCompat.renderingShadowPass()) return;
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer glow = buffer.getBuffer(AshfallRenderTypes.LIGHTNING);
        float bottom = -0.5F - CABLE_BELOW;
        float scroll = time / HELIX_PERIOD * Mth.TWO_PI;
        float flicker = 0.85F + 0.15F * Mth.sin(time * Mth.TWO_PI / 3F);
        float alpha = HELIX_ALPHA * flicker;
        int steps = Mth.ceil(CABLE_HEIGHT / HELIX_STEP);
        Matrix4f m = pose.pose();
        float prevX = 0, prevZ = 0, prevY = 0, prevA = 0;
        for (int i = 0; i <= steps; i++) {
            float y = Math.min(bottom + CABLE_HEIGHT, bottom + i * HELIX_STEP);
            float ang = y / HELIX_PITCH * Mth.TWO_PI - scroll;
            float x = Mth.cos(ang) * HELIX_RADIUS, z = Mth.sin(ang) * HELIX_RADIUS;
            // soft travelling scanlines (a brightness dip, never a gap), and both ends of the shaft fade out
            float scan = (y - time / HELIX_PERIOD * SCANLINE_EVERY) / SCANLINE_EVERY;
            scan -= Mth.floor(scan);
            float band = 0.45F + 0.55F * Mth.sin(scan * Mth.PI);
            float fade = Math.clamp(Math.min(y - bottom, bottom + CABLE_HEIGHT - y) / 8F, 0F, 1F);
            float a = alpha * band * fade;
            if (i > 0) {
                // a band wrapped round the beam's cylinder: its width runs up the axis, so it reads from every side,
                // and every quad shares its edge with the next one, so the strand never breaks
                glow.addVertex(m, prevX, prevY - HELIX_WIDTH, prevZ).setColor(0.45F, 0.8F, 1F, prevA);
                glow.addVertex(m, prevX, prevY + HELIX_WIDTH, prevZ).setColor(0.45F, 0.8F, 1F, prevA);
                glow.addVertex(m, x, y + HELIX_WIDTH, z).setColor(0.45F, 0.8F, 1F, a);
                glow.addVertex(m, x, y - HELIX_WIDTH, z).setColor(0.45F, 0.8F, 1F, a);
            }
            prevX = x;
            prevY = y;
            prevZ = z;
            prevA = a;
        }
        // the projector beam up the middle, half the strand's light
        float beamAlpha = alpha * 0.5F;
        float half = 0.06F;
        glow.addVertex(pose.pose(), -half, bottom, 0).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), half, bottom, 0).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), half, bottom + CABLE_HEIGHT, 0).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), -half, bottom + CABLE_HEIGHT, 0).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), 0, bottom, -half).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), 0, bottom, half).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), 0, bottom + CABLE_HEIGHT, half).setColor(0.45F, 0.8F, 1F, beamAlpha);
        glow.addVertex(pose.pose(), 0, bottom + CABLE_HEIGHT, -half).setColor(0.45F, 0.8F, 1F, beamAlpha);
    }

    //////////////////////////////////////
    // ********** The climber *********//
    //////////////////////////////////////

    /** The climber round the cable: hub, wheel, four spokes, three pods and the tanks (about 23 blocks across). */
    private static void climber(Shapes s, VertexConsumer c, PoseStack pose) {
        // the hub that holds the cable, a dark collar at each end
        s.prism(c, 1.2F, -1.5F, 1.5F, 12, LIGHT_STEEL, LIGHT_STEEL);
        s.prism(c, 1.45F, 1.5F, 1.9F, 12, DARK, DARK);
        s.prism(c, 1.45F, -1.9F, -1.5F, 12, DARK, DARK);
        // the wheel: dark, blue on top, gold underneath
        s.ring(c, 5F, 6.2F, -0.5F, 0.5F, 32, DARK, TANK, GOLD);
        // four spokes through the wheel: a white pod stands on the end of three, the tanks hang on the fourth
        for (int spoke = 0; spoke < 4; spoke++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, 45F + spoke * 90F);
            s.box(c, 1.2F, -0.2F, -0.2F, spoke < 3 ? 9.6F : 10.6F, 0.2F, 0.2F, DARK);
            if (spoke < 3) {
                pose.translate(9.9F, 0, 0);
                s.prism(c, 0.55F, -0.6F, 0F, 8, BLACK, BLACK);
                s.prism(c, 0.95F, 0F, 6.2F, 10, WHITE, WHITE);
                s.prism(c, 0.65F, 6.2F, 6.6F, 10, WHITE, WHITE);
            } else {
                tanks(s, c, pose);
            }
            pose.popPose();
        }
    }

    /** Six blue tanks in two rows of three on two bars across a spoke, close by the wheel; a grey cap with a nozzle under each. */
    private static void tanks(Shapes s, VertexConsumer c, PoseStack pose) {
        s.box(c, 7.7F, -0.2F, -2.9F, 8.1F, 0.2F, 2.9F, DARK);
        s.box(c, 10.2F, -0.2F, -2.9F, 10.6F, 0.2F, 2.9F, DARK);
        for (int row = 0; row < 2; row++) {
            for (int column = -1; column <= 1; column++) {
                pose.pushPose();
                pose.translate(7.9F + row * 2.5F, 0, column * 2.5F);
                s.prism(c, 1.15F, -0.75F, 6.3F, 10, TANK, TANK_DARK);
                s.prism(c, 0.95F, -1.35F, -1.05F, 10, CAP, CAP);
                s.prism(c, 0.5F, -1.6F, -1.35F, 8, NOZZLE, NOZZLE);
                pose.popPose();
            }
        }
    }

    /** Shapes of palette cells, drawn at full brightness into a vertex consumer at the pose stack's current pose. */
    private static final class Shapes {

        private final PoseStack stack;

        Shapes(PoseStack stack) {
            this.stack = stack;
        }

        /** A quad of the palette cell, the corners counter-clockwise seen from outside. */
        void quad(VertexConsumer c, int cell, float x1, float y1, float z1, float x2, float y2, float z2, float x3,
                  float y3, float z3, float x4, float y4, float z4) {
            float ux = x2 - x1, uy = y2 - y1, uz = z2 - z1, vx = x4 - x1, vy = y4 - y1, vz = z4 - z1;
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1.0E-6F) return;
            nx /= len;
            ny /= len;
            nz /= len;
            PoseStack.Pose pose = stack.last();
            float u = ((cell % 4) * 4 + 2) / 16F, v = ((cell / 4) * 4 + 2) / 16F;
            vertex(c, pose, x1, y1, z1, u, v, nx, ny, nz);
            vertex(c, pose, x2, y2, z2, u, v, nx, ny, nz);
            vertex(c, pose, x3, y3, z3, u, v, nx, ny, nz);
            vertex(c, pose, x4, y4, z4, u, v, nx, ny, nz);
        }

        private static void vertex(VertexConsumer c, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                                   float nx, float ny, float nz) {
            c.addVertex(pose.pose(), x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz)
                    ;
        }

        /** An axis-aligned box. */
        void box(VertexConsumer c, float x0, float y0, float z0, float x1, float y1, float z1, int cell) {
            quad(c, cell, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);   // +z
            quad(c, cell, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);   // -z
            quad(c, cell, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);   // +x
            quad(c, cell, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);   // -x
            quad(c, cell, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);   // +y
            quad(c, cell, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);   // -y
        }

        /** A prism of {@code sides} sides round the Y axis (a cylinder): its side in one cell, both ends in another. */
        void prism(VertexConsumer c, float radius, float y0, float y1, int sides, int cell, int ends) {
            for (int i = 0; i < sides; i++) {
                float a0 = Mth.TWO_PI * i / sides, a1 = Mth.TWO_PI * (i + 1) / sides;
                float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
                float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;
                quad(c, cell, x1, y0, z1, x0, y0, z0, x0, y1, z0, x1, y1, z1);   // the side
                quad(c, ends, x1, y1, z1, x0, y1, z0, 0, y1, 0, 0, y1, 0);       // the top
                quad(c, ends, x0, y0, z0, x1, y0, z1, 0, y0, 0, 0, y0, 0);       // the bottom
            }
        }

        /** A ring (a prism with a hole): both sides in one cell, the top and the bottom each in their own. */
        void ring(VertexConsumer c, float inner, float outer, float y0, float y1, int sides, int cell, int top,
                  int bottom) {
            for (int i = 0; i < sides; i++) {
                float a0 = Mth.TWO_PI * i / sides, a1 = Mth.TWO_PI * (i + 1) / sides;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                quad(c, cell, c1 * outer, y0, s1 * outer, c0 * outer, y0, s0 * outer, c0 * outer, y1, s0 * outer,
                        c1 * outer, y1, s1 * outer);                                                   // outside
                quad(c, cell, c0 * inner, y0, s0 * inner, c1 * inner, y0, s1 * inner, c1 * inner, y1, s1 * inner,
                        c0 * inner, y1, s0 * inner);                                                   // inside
                quad(c, top, c0 * inner, y1, s0 * inner, c1 * inner, y1, s1 * inner, c1 * outer, y1, s1 * outer,
                        c0 * outer, y1, s0 * outer);                                                   // top
                quad(c, bottom, c0 * outer, y0, s0 * outer, c1 * outer, y0, s1 * outer, c1 * inner, y0, s1 * inner,
                        c0 * inner, y0, s0 * inner);                                                   // bottom
            }
        }
    }
}
