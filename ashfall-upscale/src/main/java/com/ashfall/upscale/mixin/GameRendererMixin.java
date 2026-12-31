package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.UpscalerManager;
import com.ashfall.upscale.pipeline.WorldUpscaler;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.state.GameRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Hooks the upscaler into the frame. The world renders into {@link WorldUpscaler}'s smaller target, is
 * upscaled into the main target, and the first-person hand and GUI then draw on top at native resolution.
 *
 * <p>World code asks for its target with {@code mainRenderTarget()}, the hand and the rest of this class use
 * the field, so redirecting the method during the world pass moves exactly the world.
 *
 * <p>All hooks are required: with only some of them the world would vanish or be drawn at the wrong size.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    @Final
    private RenderTarget mainRenderTarget;

    @Shadow
    @Final
    private List<PostChain> appliedPostEffects;

    @Shadow
    @Final
    private GameRenderState gameRenderState;

    @Inject(method = "mainRenderTarget", at = @At("HEAD"), cancellable = true, require = 1)
    private void ashfallUpscale$redirectWorldTarget(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget worldTarget = WorldUpscaler.get().activeWorldTarget();
        if (worldTarget != null) {
            cir.setReturnValue(worldTarget);
        }
    }

    @Inject(method = "renderLevel", at = @At("HEAD"), require = 1)
    private void ashfallUpscale$beginWorldPass(CallbackInfo ci) {
        WorldUpscaler.get().begin(this.mainRenderTarget, this.gameRenderState.levelRenderState.cameraRenderState);
    }

    @ModifyArg(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
            ),
            index = 0,
            require = 1
    )
    private Matrix4f ashfallUpscale$jitterWorldProjection(Matrix4f projection) {
        return WorldUpscaler.get().captureAndJitter(projection);
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
            ),
            require = 1
    )
    private void ashfallUpscale$upscaleWorld(CallbackInfo ci) {
        // Without post effects the game clears the main depth right after this, so nobody would read it
        WorldUpscaler.get().end(this.mainRenderTarget, this.gameRenderState.levelRenderState,
                !this.appliedPostEffects.isEmpty());
        UpscalerManager.get().beginHandPass();
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"
            )
    )
    private void ashfallUpscale$beginNativeGuiPass(CallbackInfo ci) {
        UpscalerManager.get().beginGuiPass();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void ashfallUpscale$endFrame(CallbackInfo ci) {
        UpscalerManager.get().endFrame();
    }
}
