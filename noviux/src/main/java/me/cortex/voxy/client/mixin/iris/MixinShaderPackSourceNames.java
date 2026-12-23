package me.cortex.voxy.client.mixin.iris;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.shaderpack.include.ShaderPackSourceNames;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Voxy (local port): adds the voxy patch file names to the files Iris looks for in a pack. Same as Voxy's mixin, without MixinExtras. */
@Mixin(value = ShaderPackSourceNames.class, remap = false)
public class MixinShaderPackSourceNames {
    @Inject(method = "findPotentialStarts", at = @At("RETURN"), cancellable = true)
    private static void voxy$injectVoxyShaderPatch(CallbackInfoReturnable<ImmutableList<String>> cir) {
        var builder = ImmutableList.<String>builder();
        builder.addAll(cir.getReturnValue());
        builder.add("voxy.json");
        builder.add("voxy_opaque.glsl");
        builder.add("voxy_translucent.glsl");
        builder.add("voxy_taa.glsl");
        //Photon v1.4 keeps the patch glsl in /program (found from the pack root directory)
        builder.add("program/voxy_opaque.glsl");
        builder.add("program/voxy_translucent.glsl");
        builder.add("program/voxy_taa.glsl");
        cir.setReturnValue(builder.build());
    }
}
