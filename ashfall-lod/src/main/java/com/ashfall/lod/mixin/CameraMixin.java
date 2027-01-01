package com.ashfall.lod.mixin;

import com.ashfall.lod.render.LodClient;
import net.minecraft.client.Camera;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the camera see as far as the LOD reaches. The game's depth buffer runs backwards, so nearby precision stays. */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    private float depthFar;

    @Inject(method = "update", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Camera;depthFar:F", opcode = Opcodes.PUTFIELD,
            ordinal = 0, shift = At.Shift.AFTER), require = 1)
    private void ashfall_lod$reachLod(CallbackInfo ci) {
        depthFar = Math.max(depthFar, LodClient.farPlane());
    }
}
