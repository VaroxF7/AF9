package me.cortex.voxy.client.core.rendering;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Track B: 32-bit Reverse-Z for the no-shader pipeline ({@code NormalRenderPipeline}) only.
 * <p>
 * Off by default. {@code -Dnoviux.reverseZ=true} turns it on; the Iris pipeline always stays standard Z (shader packs read the LOD depth).
 * When on, the LOD-internal stages (bound mask, depth seed, Hi-Z, traversal, occlusion raster, section draws, SSAO) run with
 * {@code glClipControl(GL_LOWER_LEFT, GL_ZERO_TO_ONE)}, a projection that maps [near, far] to [1, 0], a {@code GL_DEPTH32F_STENCIL8} LOD depth
 * buffer and {@code GL_GEQUAL}; everything is put back to {@code GL_NEGATIVE_ONE_TO_ONE} + {@code GL_LEQUAL} before the final blit, which converts
 * the LOD depth back to the game's standard Z.
 * <p>
 * Shaders get {@code USE_REVERSE_Z} (see util/depthutils.glsl: NEAR = 1, FAR = 0, min reduction) where they need it.
 */
public final class ReverseZ {
    private ReverseZ() {}

    /** -Dnoviux.reverseZ=true; read once, a change needs a game restart (shaders are compiled with it) */
    public static final boolean REQUESTED = Boolean.getBoolean("noviux.reverseZ");

    /** depth value of the near plane in window space */
    public static float near(boolean reverseZ) {
        return reverseZ ? 1.0f : 0.0f;
    }

    /** depth value of the far plane in window space (also the "nothing drawn" clear value) */
    public static float far(boolean reverseZ) {
        return reverseZ ? 0.0f : 1.0f;
    }

    /**
     * Rewrites the depth row of a perspective projection (m23 = -1, m33 = 0, as the game's / JOML's perspective) so that clip space z in
     * {@code GL_ZERO_TO_ONE} maps view distance {@code near} to depth 1 and {@code far} to depth 0:
     * z_clip = z_view * n/(f-n) + n*f/(f-n), w_clip = -z_view.
     */
    public static Matrix4f setReverseDepthRow(Matrix4f perspective, float near, float far) {
        return perspective
                .m22(near / (far - near))
                .m32(far * near / (far - near));
    }

    /**
     * JOML's {@code FrustumIntersection.set(mvp, false)} assumes clip z in [-w, w] (near = row3 + row2, far = row3 - row2). With a reverse
     * zero-to-one projection clip z is in [0, w] with w at the near plane: near is {@code row3 - row2} (z <= w) and far is {@code row2} (z >= 0).
     * Overwrites planes 4 (near) and 5 (far) of the extracted planes, unnormalised like JOML's (frustum.glsl only uses the sign).
     */
    public static void fixFrustumPlanes(Matrix4f mvp, Vector4f[] planes) {
        planes[4].set(mvp.m03() - mvp.m02(), mvp.m13() - mvp.m12(), mvp.m23() - mvp.m22(), mvp.m33() - mvp.m32());
        planes[5].set(mvp.m02(), mvp.m12(), mvp.m22(), mvp.m32());
    }
}
