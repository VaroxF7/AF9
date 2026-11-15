package me.cortex.voxy.client.core;

import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.hierachical.NodeCleaner;
import me.cortex.voxy.client.core.rendering.section.backend.AbstractSectionRenderer;

import java.util.function.BooleanSupplier;

import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL43.GL_DEPTH_STENCIL_TEXTURE_MODE;
import static org.lwjgl.opengl.GL45C.glTextureParameterf;

/**
 * Local Forge port: LOD pipeline for Oculus/Iris shader packs (Photon's packed G-buffer). The LOD quads are drawn straight into the pack's terrain
 * framebuffer during its terrain pass, so the pack lights, shadows and fogs them like normal terrain. Output encoding follows Photon's
 * program/gbuffers_all_solid.fsh (gbuffer_data_0 / gbuffer_data_1), depth is remapped into the pack's (vanilla) projection.
 */
public class PackRenderPipeline extends AbstractRenderPipeline {
    /** the pack's gbuffer framebuffer bound when the terrain pass hook runs; set by ClientHooks before rendering */
    public static volatile int PACK_FBO;

    private int lastW = -1, lastH = -1;

    protected PackRenderPipeline(RenderProperties properties, AsyncNodeManager nodeManager, NodeCleaner nodeCleaner, HierarchicalOcclusionTraverser traversal, BooleanSupplier frexSupplier) {
        super(properties, nodeManager, nodeCleaner, traversal, frexSupplier, false);
    }

    @Override
    protected int setup(Viewport<?> viewport, int sourceDepthTex, int srcWidth, int srcHeight) {
        if (this.lastW != viewport.width || this.lastH != viewport.height) {
            this.lastW = viewport.width;
            this.lastH = viewport.height;
            this.fb.resize(viewport.width, viewport.height);
            glTextureParameterf(this.fb.getDepthTex().id, GL_DEPTH_STENCIL_TEXTURE_MODE, GL_DEPTH_COMPONENT);
        }
        //own depth is only used for the occlusion culling of LOD nodes
        this.initDepthStencil(viewport, sourceDepthTex, this.fb.framebuffer.id, srcWidth, srcHeight, viewport.width, viewport.height);
        return this.fb.getDepthTex().id;
    }

    @Override
    protected void postOpaquePreTranslucent(Viewport<?> viewport, int sourceDepthTexture) {
    }

    private void bindPack(Viewport<?> viewport) {
        glBindFramebuffer(GL_FRAMEBUFFER, PACK_FBO);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_BLEND);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(true);
        glColorMask(true, true, true, true);
        //lod near/far and the pack's (vanilla) near/far, used to remap depth into the pack's projection
        var vp = viewport.vanillaProjection;
        float m22 = vp.m22(), m32 = vp.m32();
        float vn = m32 / (m22 - 1.0f), vf = m32 / (m22 + 1.0f);
        glUniform4f(20, viewport.nearPlane, viewport.farPlane, vn, vf);
        glUniform4f(21, VoxyRenderSystem.getVanillaRenderDistance(), 0, 0, 0);
    }

    @Override
    public void free() {
        super.free0();
    }

    @Override
    public void setupAndBindOpaque(Viewport<?> viewport) {
        this.bindPack(viewport);
    }

    @Override
    public void setupAndBindTranslucent(Viewport<?> viewport) {
        //LOD water goes into the same G-buffer as an opaque surface for now (the pack's own water pass is separate)
        this.bindPack(viewport);
    }

    @Override
    public String patchOpaqueShader(AbstractSectionRenderer<?, ?> renderer, String input) {
        return patch(input);
    }

    @Override
    public String patchTranslucentShader(AbstractSectionRenderer<?, ?> renderer, String input) {
        return patch(input);
    }

    private static final String DECL = "layout(location = 0) out vec4 gbuffer_data_0;\n"
            + "layout(location = 1) out vec4 gbuffer_data_1;\n"
            + "layout(location = 20) uniform vec4 packProj;\n"
            + "layout(location = 21) uniform vec4 packExtra;\n";

    private static final String IMPL = String.join("\n",
            "",
            "float ph_pack_unorm_2x8(vec2 v) {",
            "    return dot(floor(255.0 * v + 0.5), vec2(1.0 / 65535.0, 256.0 / 65535.0));",
            "}",
            "float ph_pack_unorm_2x8(float x, float y) { return ph_pack_unorm_2x8(vec2(x, y)); }",
            "vec2 ph_sign_non_zero(vec2 v) { return vec2(v.x >= 0.0 ? 1.0 : -1.0, v.y >= 0.0 ? 1.0 : -1.0); }",
            "vec2 ph_encode_unit_vector(vec3 v) {",
            "    vec2 p = v.xy * (1.0 / (abs(v.x) + abs(v.y) + abs(v.z)));",
            "    p = v.z <= 0.0 ? ((1.0 - abs(p.yx)) * ph_sign_non_zero(p)) : p;",
            "    return 0.5 * p + 0.5;",
            "}",
            "vec3 ph_faceNormal(uint face) {",
            "    //0 down, 1 up, 2 north(-z), 3 south(+z), 4 west(-x), 5 east(+x)",
            "    if (face == 0u) return vec3(0.0, -1.0, 0.0);",
            "    if (face == 1u) return vec3(0.0, 1.0, 0.0);",
            "    if (face == 2u) return vec3(0.0, 0.0, -1.0);",
            "    if (face == 3u) return vec3(0.0, 0.0, 1.0);",
            "    if (face == 4u) return vec3(-1.0, 0.0, 0.0);",
            "    return vec3(1.0, 0.0, 0.0);",
            "}",
            "",
            "void voxy_emitFragment(VoxyFragmentParameters p) {",
            "    vec4 col = p.sampledColour;",
            "    col.rgb *= p.tinting.rgb;",
            "    //lightMap is a vanilla lightmap uv, (level+0.5)/16, Photon wants level/15 (block, sky)",
            "    vec2 light = clamp((p.lightMap * 16.0 - 0.5) / 15.0, 0.0, 1.0);",
            "    vec3 n = ph_faceNormal(p.face);",
            "    vec2 en = ph_encode_unit_vector(n);",
            "",
            "    gbuffer_data_0.x = ph_pack_unorm_2x8(col.rg);",
            "    gbuffer_data_0.y = ph_pack_unorm_2x8(col.b, 0.0);",
            "    gbuffer_data_0.z = ph_pack_unorm_2x8(en);",
            "    gbuffer_data_0.w = ph_pack_unorm_2x8(light);",
            "    gbuffer_data_1 = vec4(en, 0.0, 0.0);",
            "",
            "    //remap the lod depth into the pack's projection: lod window depth -> view distance -> pack window depth",
            "    float zn = gl_FragCoord.z * 2.0 - 1.0;",
            "    float vz = 2.0 * packProj.x * packProj.y / ((packProj.y + packProj.x) - zn * (packProj.y - packProj.x));",
            "    float vn = packProj.z;",
            "    float vf = packProj.w;",
            "    //inside the vanilla render distance the depth is exact. Beyond it the distance is compressed into the range up to 0.9 of the pack's far plane,",
            "    //so the pack's fog/lighting see the LOD as a bit further than the vanilla edge instead of everything sitting on the far plane",
            "    float a = packExtra.x;",
            "    float pseudo = vz;",
            "    //Photon border fog starts around 0.6 of its far plane: keep the LOD between 1.4 render distances and 0.62 far so it is lit but barely fogged,",
            "    //and always further than any vanilla terrain (which ends at about the render distance) so depth ordering against vanilla stays right",
            "    if (vz > a) pseudo = a * 1.4 + (0.62 * vf - a * 1.4) * (1.0 - a / vz);",
            "    float zv = ((vf + vn) - 2.0 * vf * vn / pseudo) / (vf - vn);",
            "    float d = zv * 0.5 + 0.5;",
            "    gl_FragDepth = clamp(d, 0.0, 0.99999);",
            "}",
            "");

    private static String patch(String input) {
        int nl = input.indexOf('\n');
        return input.substring(0, nl + 1) + DECL + input.substring(nl + 1) + "\n" + IMPL;
    }
}
