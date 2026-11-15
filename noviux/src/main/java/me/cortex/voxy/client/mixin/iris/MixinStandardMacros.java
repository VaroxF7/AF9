package me.cortex.voxy.client.mixin.iris;

import com.google.common.collect.ImmutableList;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.iris.IrisShaderPatch;
import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.helpers.StringPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Voxy (local port): defines VOXY in packs. Same as Voxy's mixin, without MixinExtras. */
@Mixin(value = StandardMacros.class, remap = false)
public abstract class MixinStandardMacros {
    @Inject(method = "createStandardEnvironmentDefines", at = @At("RETURN"), cancellable = true)
    private static void voxy$injectVoxyDefine(CallbackInfoReturnable<ImmutableList<StringPair>> cir) {
        if (IrisUtil.SHADER_SUPPORT) {
            var builder = ImmutableList.<StringPair>builder();
            builder.addAll(cir.getReturnValue());
            builder.add(new StringPair("VOXY", Integer.toString(IrisShaderPatch.SHADER_DEFINE_VERSION)));
            cir.setReturnValue(builder.build());
        }
    }
}
