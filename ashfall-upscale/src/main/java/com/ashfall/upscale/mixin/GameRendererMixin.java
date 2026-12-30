package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.HaltonJitter;
import com.ashfall.upscale.pipeline.UpscalerManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coordinates Ashfall's World-vs-UI resolution split and strictly world-scoped Halton(2, 3)
 * projection jitter inside {@link GameRenderer}.
 *
 * <p>First-person hand rendering ({@code render3dHud}) and Minecraft 26.4 {@code GuiGraphicsExtractor}
 * HUD/screen passes are explicitly excluded from jitter and run at crisp 100% native display resolution.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void ashfallUpscale$beginWorldPass(CallbackInfo ci) {
        if (this.minecraft != null && this.minecraft.getWindow() != null) {
            UpscalerManager.get().beginWorldPass(
                    this.minecraft.getWindow().getWidth(),
                    this.minecraft.getWindow().getHeight()
            );
        }
    }

    @ModifyArg(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/PerspectiveProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
            ),
            index = 0
    )
    private Matrix4f ashfallUpscale$applyWorldHaltonJitter(Matrix4f projectionMatrix) {
        UpscalerManager manager = UpscalerManager.get();
        HaltonJitter jitter = manager.haltonJitter();
        if (!jitter.isWorldCameraPassActive() || !manager.splitState().isUpscalingEnabled()) {
            return projectionMatrix;
        }
        float[] colMajor = new float[16];
        projectionMatrix.get(colMajor);
        if (jitter.applyToProjectionMatrix(
                colMajor,
                manager.splitState().renderWidth(),
                manager.splitState().renderHeight(),
                true
        )) {
            projectionMatrix.set(colMajor);
        }
        return projectionMatrix;
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
            )
    )
    private void ashfallUpscale$transitionToNativeHandPass(CallbackInfo ci) {
        // End world jitter scope and switch to native resolution before 3D hand rendering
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
