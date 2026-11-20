package me.cortex.voxy.client.iris;

import me.cortex.voxy.client.core.compat.DhUniformBridge;
import net.irisshaders.iris.gl.sampler.GlSampler;
import net.irisshaders.iris.gl.sampler.SamplerHolder;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;

public class VoxySamplers {
    public static void addSamplers(IrisRenderingPipeline pipeline, SamplerHolder samplers) {
        var patchData = ((IGetVoxyPatchData)pipeline).voxy$getPatchData();
        if (patchData == null) {
            if (DhUniformBridge.isActive()) {
                samplers.addDynamicSampler(
                        TextureType.TEXTURE_2D,
                        DhUniformBridge::getActiveLodDepthTexId,
                        VoxyGlSamplers.mippedNearest(),
                        "dhDepthTex", "dhDepthTex0", "dhDepthTex1"
                );
            }
            return;
        }
        {
            //only on old Oculus/Mekalus (colortex0-15): colortex16 does not exist there (the patch's draw target for it is dropped), give the pack's sampler of that name a black
            // texture so it reads "no data" instead of whatever is bound to unit 0. Neovis has colortex0-31 and binds the real colortex16 itself.
            if (IrisShaderPatch.MAX_RENDER_TARGETS <= 16 && samplers.hasSampler("colortex16")) {
                samplers.addDynamicSampler(TextureType.TEXTURE_2D, VoxyDummyTexture::id, VoxyGlSamplers.mippedNearest(), "colortex16");
            }
            String[] opaqueNames = new String[]{"vxDepthTexOpaque"};
            String[] translucentNames = new String[]{"vxDepthTexTrans"};
            /*
            if (IrisShaderPatch.IMPERSONATE_DISTANT_HORIZONS) {
                opaqueNames = new String[]{"vxDepthTexOpaque", "dhDepthTex1"};
                translucentNames = new String[]{"vxDepthTexTrans", "dhDepthTex", "dhDepthTex0"};
            }*/

            //TODO replace ()->0 with the actual depth texture id
            samplers.addDynamicSampler(TextureType.TEXTURE_2D, () -> {
                var pipeData = ((IGetIrisVoxyPipelineData)pipeline).voxy$getPipelineData();
                if (pipeData == null) {
                    return VoxyDummyTexture.farDepthId();
                }
                if (pipeData.thePipeline == null) {
                    return VoxyDummyTexture.farDepthId();
                }

                //In theory the first frame could be null
                var dt = pipeData.thePipeline.fb.getDepthTex();
                if (dt == null) {
                    return VoxyDummyTexture.farDepthId();
                }
                return dt.id;
            }, VoxyGlSamplers.mippedNearest(), opaqueNames);

            samplers.addDynamicSampler(TextureType.TEXTURE_2D, () -> {
                var pipeData = ((IGetIrisVoxyPipelineData)pipeline).voxy$getPipelineData();
                if (pipeData == null) {
                    return VoxyDummyTexture.farDepthId();
                }
                if (pipeData.thePipeline == null) {
                    return VoxyDummyTexture.farDepthId();
                }
                //In theory the first frame could be null
                var dt = pipeData.thePipeline.fbTranslucent.getDepthTex();
                if (dt == null) {
                    return VoxyDummyTexture.farDepthId();
                }
                return dt.id;
            }, VoxyGlSamplers.mippedNearest(), translucentNames);
        }
    }
}
