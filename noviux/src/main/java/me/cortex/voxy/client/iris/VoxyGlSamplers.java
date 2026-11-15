package me.cortex.voxy.client.iris;

import net.irisshaders.iris.gl.sampler.GlSampler;

/** Oculus (Iris 1.8 for 1.20.1) takes a GlSampler object where newer Iris takes a Supplier and has constants. Min filter NEAREST_MIPMAP_NEAREST, mag NEAREST. */
public final class VoxyGlSamplers {
    private VoxyGlSamplers() {}
    private static GlSampler mipped;
    public static GlSampler mippedNearest() {
        if (mipped == null) mipped = new GlSampler(false, true, false, false);
        return mipped;
    }
}
