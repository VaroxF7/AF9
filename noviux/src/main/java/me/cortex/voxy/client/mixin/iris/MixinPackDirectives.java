package me.cortex.voxy.client.mixin.iris;

import me.cortex.voxy.client.iris.IGetVoxyPatchData;
import me.cortex.voxy.client.iris.IVoxyPatchHolder;
import me.cortex.voxy.client.iris.IrisShaderPatch;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Voxy (local port): the program set's Voxy patch is also kept on its PackDirectives. The Iris pipeline takes the PackDirectives first thing in its constructor,
 * before it builds the begin/prepare/deferred/composite programs; upstream Voxy hands the patch to the pipeline at that point (constructor INVOKE injection,
 * which Forge's Mixin rejects), so those programs get the vxDepthTexOpaque/vxDepthTexTrans samplers. Reading it from here gives the same result.
 */
@Mixin(value = PackDirectives.class, remap = false)
public class MixinPackDirectives implements IGetVoxyPatchData, IVoxyPatchHolder {
    @Unique private IrisShaderPatch voxy$patch;

    @Override
    public IrisShaderPatch voxy$getPatchData() {
        return this.voxy$patch;
    }

    @Override
    public void voxy$setPatchData(IrisShaderPatch patch) {
        this.voxy$patch = patch;
    }
}
