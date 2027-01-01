package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.ShaderPackCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Patches the source files of shader packs, see {@link com.ashfall.upscale.pipeline.ShaderPackPatches}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.include.IncludeGraph", remap = false)
public abstract class IrisIncludeGraphMixin {

    @Inject(method = "readFile", at = @At("RETURN"), cancellable = true)
    private static void ashfallUpscale$patchSource(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(ShaderPackCompat.patchSource(cir.getReturnValue()));
    }

    @Inject(method = "<init>(Ljava/nio/file/Path;Lcom/google/common/collect/ImmutableList;Z)V", at = @At("RETURN"))
    private void ashfallUpscale$sourcesRead(CallbackInfo ci) {
        ShaderPackCompat.onSourcesRead();
    }
}
