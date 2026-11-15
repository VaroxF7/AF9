package me.cortex.voxy.client.mixin.iris;

import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.iris.IGetIrisVoxyPipelineData;
import me.cortex.voxy.client.iris.IGetVoxyPatchData;
import me.cortex.voxy.client.iris.IrisShaderPatch;
import me.cortex.voxy.client.iris.IrisVoxyRenderPipelineData;
import me.cortex.voxy.common.Logger;
import net.irisshaders.iris.gl.buffer.ShaderStorageBufferHolder;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Voxy (local port). Original Voxy injects into the constructor of the pipeline (INVOKE with a shift), which this Mixin version rejects for constructors.
 * The pipeline data is built at the head of createSetupComputes instead: it is the first thing the constructor calls that creates programs, i.e. before any
 * sampler holder asks for the Voxy samplers. It can be called several times (one per stage), the data is built only once.
 */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public class MixinIrisRenderingPipeline implements IGetVoxyPatchData, IGetIrisVoxyPipelineData {
    @Shadow @Final private CustomUniforms customUniforms;
    @Shadow private ShaderStorageBufferHolder shaderStorageBufferHolder;
    @Unique IrisShaderPatch patchData;
    @Unique IrisVoxyRenderPipelineData pipeline;
    @Unique boolean voxy$built;

    /**
     * The LOD renderer's Iris pipeline lives exactly as long as the Iris pipeline it was built from (its framebuffers attach the pack's render targets, the pack's samplers read
     * its depth textures): when Iris destroys this pipeline (pack reload, option change, shader toggle) the LOD renderer is shut down right away, before the render targets go,
     * and rebuilt on the next frame on the new pipeline.
     */
    @Inject(method = "destroy", at = @At("HEAD"))
    private void voxy$dropLodRendererWithIris(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        try {
            var holder = me.cortex.voxy.client.core.IVoxyRenderSystemHolder.getNullableHolder();
            if (holder != null && holder.voxy$getRenderSystem() != null && holder.voxy$getRenderSystem().isIrisPipeline()) {
                Logger.info("Voxy: the shader pack pipeline is being destroyed, shutting the LOD renderer down");
                holder.voxy$shutdownRenderer();
            }
        } catch (Throwable t) {
            Logger.error("Voxy: could not shut the LOD renderer down with the shader pipeline", t);
        }
    }

    @Inject(method = "createSetupComputes", at = @At("HEAD"))
    private void voxy$injectPipeline(ComputeSource[] sources, ProgramSet programSet, TextureStage stage, CallbackInfoReturnable<ComputeProgram[]> cir) {
        if (this.voxy$built) return;
        this.voxy$built = true;
        if (!IrisUtil.SHADER_SUPPORT) return;
        try {
            this.patchData = ((IGetVoxyPatchData) programSet).voxy$getPatchData();
            if (this.patchData != null) {
                this.pipeline = IrisVoxyRenderPipelineData.buildPipeline((IrisRenderingPipeline) (Object) this, this.patchData, this.customUniforms, this.shaderStorageBufferHolder);
                Logger.info("Voxy: built the shader pack LOD pipeline data");
            }
        } catch (Throwable t) {
            Logger.error("Voxy: failed to build the shader pack LOD pipeline data, the pack runs without LOD patch", t);
            this.patchData = null;
            this.pipeline = null;
        }
    }

    @Shadow @Final private net.irisshaders.iris.shaderpack.properties.PackDirectives packDirectives;

    /**
     * Upstream Voxy hands the patch to the pipeline first thing in its constructor, so the begin/prepare/deferred/composite programs built before
     * createSetupComputes also get the vxDepthTexOpaque/vxDepthTexTrans samplers (Photon's deferred and composite passes read them). Until the patch is taken
     * over at createSetupComputes it is read from the PackDirectives the constructor already holds. Once the pipeline data failed to build, there is none.
     */
    @Override
    public IrisShaderPatch voxy$getPatchData() {
        if (this.patchData == null && !this.voxy$built && IrisUtil.SHADER_SUPPORT && this.packDirectives instanceof IGetVoxyPatchData early) {
            return early.voxy$getPatchData();
        }
        return this.patchData;
    }

    /** HEAD of beginLevelRendering: once per frame, after the main framebuffer clear, before the shadow pass. The LOD viewport for this frame is set up here, like upstream Voxy. */
    @Inject(method = "beginLevelRendering", at = @At("HEAD"))
    private void voxy$prepareLodFrame(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        try {
            me.cortex.voxy.forge.IrisTerrainPass.onBeginLevelRendering();
        } catch (Throwable t) {
            Logger.error("Voxy: preparing the LOD frame failed", t);
        }
    }

    @Override
    public IrisVoxyRenderPipelineData voxy$getPipelineData() {
        return this.pipeline;
    }
}
