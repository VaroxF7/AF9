package me.cortex.voxy.client.core;

import me.cortex.voxy.client.core.gl.shader.Shader;

import static org.lwjgl.opengl.GL11C.*;

public record RenderProperties(boolean isZero2One, boolean isReverseZ, boolean useBlockAtlasUVs) {

    public <T extends Shader.Builder<J>, J extends Shader> T apply(T builder) {
        return (T) builder.defineIf("USE_ZERO_ONE_DEPTH", this.isZero2One)
                .defineIf("USE_REVERSE_Z", this.isReverseZ);
    }

    public int closerEqualDepthCompare() {
        return this.isReverseZ?GL_GEQUAL:GL_LEQUAL;
    }

    public int closerDepthCompare() {
        return this.isReverseZ?GL_GREATER:GL_LESS;
    }

    public int furtherDepthCompare() {
        return this.isReverseZ?GL_LESS:GL_GREATER;
    }

    public float clearDepth() {
        return this.isReverseZ?0.0f:1.0f;
    }

    public float inverseClearDepth() {
        return this.isReverseZ?1.0f:0.0f;
    }







    /** depth(+stencil) format of the LOD framebuffers: reversed Z needs a float depth buffer */
    public int depthStencilFormat() {
        return this.isReverseZ ? org.lwjgl.opengl.GL30C.GL_DEPTH32F_STENCIL8 : org.lwjgl.opengl.GL30C.GL_DEPTH24_STENCIL8;
    }

    /** -Dnoviux.reverseZ=true switches the reversed float depth ON (experimental: far trees went missing in the first test, so it is off by default) */
    private static final boolean REVERSE_Z_ALLOWED = "true".equalsIgnoreCase(System.getProperty("noviux.reverseZ", "false"));

    public static RenderProperties getRenderProperties() {
        //Without a shader pack the LOD uses reversed Z with a 32 bit float depth buffer and 0..1 clip depth (glClipControl around the LOD draw, see VoxyRenderSystem):
        // with standard 24 bit Z and a 48000 block far plane the depth steps are 0.07 blocks at 3000 blocks and thin faces (snow layers) flicker.
        // Shader pack paths keep standard Z: the pack's own patches are written for it.
        boolean pack = me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled();
        boolean reverse = REVERSE_Z_ALLOWED && !pack;
        return new RenderProperties(reverse, reverse, false);
    }
}
