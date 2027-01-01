package com.ashfall.core.client.skin;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.client.render.IrisCompat;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRender;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderManager;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The moving parts of the Orbital Array Mk2's tower, drawn from the controller: the wheels turning in place of their blocks
 * ({@link TurningRings} hides those), the light ({@link RingDraw}) and the wafer in the chamber. Everything is drawn in the
 * pattern's own space (right / up / back from the controller), so one basis, taken from the controller's facing, puts it
 * into the world.
 */
public class OrbitalTowerRender extends DynamicRender<OrbitalLithographyMachine, OrbitalTowerRender> {

    private static final OrbitalTowerRender INSTANCE = new OrbitalTowerRender();
    public static final MapCodec<OrbitalTowerRender> CODEC = MapCodec.unit(INSTANCE);
    public static final DynamicRenderType<OrbitalLithographyMachine, OrbitalTowerRender> TYPE = new DynamicRenderType<>(CODEC);

    /** Seen from up to 12 chunks off (the tower is 99 blocks tall and its lance 22 more, the big ring 73 across). */
    private static final int VIEW_DISTANCE = 192;

    /** Typed as GT's base class, so common code that builds a model never loads this client class. */
    public static DynamicRender<?, ?> create() {
        return INSTANCE;
    }

    /** Client, before the models are built (mod construction). */
    public static void register() {
        DynamicRenderManager.register(AshfallCore.id("orbital_tower"), TYPE);
    }

    @Override
    public DynamicRenderType<OrbitalLithographyMachine, OrbitalTowerRender> getType() {
        return TYPE;
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE;
    }

    /** To the nearest point of the whole tower, so a player under the foot still sees it. */
    @Override
    public boolean shouldRender(OrbitalLithographyMachine machine, Vec3 cameraPos) {
        BlockPos pos = machine.getBlockPos();
        if (!machine.isFormed() || !(TurningRings.isTracked(pos) || TurningRings.isIdle(pos))) return false;
        return getRenderBoundingBox(machine).distanceToSqr(cameraPos) <= (double) VIEW_DISTANCE * VIEW_DISTANCE;
    }

    @Override
    public boolean shouldRenderOffScreen(OrbitalLithographyMachine machine) {
        return true;
    }

    /** The whole tower: down to the foot and the lance (22 blocks under it) and out to the big ring. */
    @Override
    public AABB getRenderBoundingBox(OrbitalLithographyMachine machine) {
        AABB box = new AABB(machine.getBlockPos());
        if (!machine.isFormed() || !machine.isExtended()) return box;
        int reach = OrbitalLithographyMachine.HALF_WIDTH_MK2 + 3;
        return box.minmax(new AABB(TurningRings.at(machine, -reach, -reach, 0)))
                .minmax(new AABB(TurningRings.at(machine, reach, reach, 125)));
    }

    @Override
    public void render(OrbitalLithographyMachine machine, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || IrisCompat.renderingShadowPass()) return;
        BlockPos pos = machine.getBlockPos();
        boolean turning = TurningRings.isTracked(pos);
        if (!machine.isFormed() || !turning && !TurningRings.isIdle(pos)) return;
        poseStack.pushPose();
        applyBasis(machine, poseStack);
        if (turning) {
            RingDraw.draw(machine, machine.getRecipeLogic().isWorking(), partialTick, poseStack, buffer);
        } else {
            WaferDraw.drawIdle(poseStack, buffer, level.getGameTime() + partialTick);
        }
        poseStack.popPose();
    }

    /**
     * Puts the pattern's space in place: the model's origin is the controller block's minimum corner, its axes the
     * controller's right / up / back.
     */
    private static void applyBasis(MetaMachine self, PoseStack poseStack) {
        Direction front = self.getFrontFacing(), upwards = self.getUpwardsFacing();
        Direction r = RelativeDirection.RIGHT.getRelativeFacing(front, upwards, false);
        Direction u = RelativeDirection.UP.getRelativeFacing(front, upwards, false);
        Direction b = RelativeDirection.BACK.getRelativeFacing(front, upwards, false);
        Matrix4f basis = new Matrix4f(
                r.getStepX(), r.getStepY(), r.getStepZ(), 0,
                u.getStepX(), u.getStepY(), u.getStepZ(), 0,
                b.getStepX(), b.getStepY(), b.getStepZ(), 0,
                0, 0, 0, 1);
        // turn about the block's middle
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.last().pose().mul(basis);
        poseStack.last().normal().mul(new Matrix3f(basis));
        poseStack.translate(-0.5, -0.5, -0.5);
    }
}
