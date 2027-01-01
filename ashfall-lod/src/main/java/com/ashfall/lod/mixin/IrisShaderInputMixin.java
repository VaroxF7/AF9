package com.ashfall.lod.mixin;

import com.ashfall.lod.render.PackShaders;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;

/** Gives the LOD its own version of a pack's shaders, see {@link PackShaders}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.ExtendedShader", remap = false)
public abstract class IrisShaderInputMixin implements PackShaders.Changed {

    @Unique
    private Map<Object, String> ashfall_lod$sources;

    @Inject(method = "inputSources", at = @At("HEAD"), cancellable = true, remap = false)
    private void ashfall_lod$readQuads(List<VertexFormat> formats, CallbackInfoReturnable<Map<?, ?>> cir) {
        if (!PackShaders.isLod(formats)) {
            return;
        }
        if (ashfall_lod$sources == null) {
            ashfall_lod$sources = PackShaders.forLod(this);
        }
        if (ashfall_lod$sources != null) {
            cir.setReturnValue(ashfall_lod$sources);
        }
    }
}
