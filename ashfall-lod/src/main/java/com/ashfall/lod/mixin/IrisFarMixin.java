package com.ashfall.lod.mixin;

import com.ashfall.lod.render.LodClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells shader packs that the world goes on beyond the loaded chunks, else their fog would hide the LOD. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CameraUniforms", remap = false)
public abstract class IrisFarMixin {

    @Inject(method = "getRenderDistanceInBlocks", at = @At("RETURN"), cancellable = true, remap = false)
    private static void ashfall_lod$reachLod(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(Math.max(cir.getReturnValueI(), (int) LodClient.range()));
    }
}
