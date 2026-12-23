package me.cortex.voxy.forge;

import com.mojang.blaze3d.vertex.PoseStack;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL45C;

/**
 * Noviux clouds: replace the vanilla cloud mesh (about 384 blocks, clipped by the vanilla far plane, not sorted against the LOD depth) with a ray marched
 * cloud layer that reaches out to the LOD render distance and is depth tested against both the vanilla depth buffer and the LOD depth buffer.
 * Same cloud texture, cell size (12 blocks), height, thickness, colour, scroll speed and Fast/Fancy setting as vanilla. Cosmetic, client only.
 * Not used while a shader pack is active (the pack draws its own clouds); the vanilla renderer then runs as normal.
 */
public final class NoviuxClouds {
    private NoviuxClouds() {}

    // ---- LOD depth of this frame, published by the LOD pipeline when it finishes ----
    private static volatile long frame = 0;
    private static long lodFrame = -1;
    private static int lodDepthTex;
    private static int lodW, lodH;
    private static boolean lodReverse, lodZeroOne;
    private static final Matrix4f LOD_MVP = new Matrix4f();

    public static long frame() {
        return frame;
    }

    public static boolean lodAvailable() { return lodFrame == frame && lodDepthTex != 0; }
    public static int lodDepthTex() { return lodDepthTex; }
    public static int lodWidth() { return lodW; }
    public static int lodHeight() { return lodH; }
    public static Matrix4f lodMvp() { return LOD_MVP; }
    public static boolean lodReverse() { return lodReverse; }
    public static boolean lodZeroOne() { return lodZeroOne; }

    /** called once per rendered frame (before the level renders) */
    public static void nextFrame() {
        frame++;
    }

    /**
     * Where the clouds end: the LOD distance (the same edge NormalRenderPipeline fades the LOD at), never less than the vanilla render distance.
     * Both cloud renderers stop here, horizontally, like the LOD.
     */
    public static float cloudLimitBlocks() {
        float lod = VoxyConfig.CONFIG.sectionRenderDistance * 32f * 16f - 32f;
        float vanilla = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16f;
        return Math.max(Math.max(lod, vanilla), 512f);
    }

    /** height of the cloud layer: the cloud height setting, or the dimension's own (NaN = this dimension has no clouds) */
    public static float cloudHeight(net.minecraft.client.multiplayer.ClientLevel level) {
        float h = level.effects().getCloudHeight();
        if (Float.isNaN(h)) return h;
        int set = VoxyConfig.CONFIG.cloudHeight;
        return set > 0 ? set : h;
    }

    /** share of {@link #cloudLimitBlocks()} over which the clouds fade out: the LOD's own fade band when the LOD fades, else 15% */
    public static float cloudFadeBand() {
        return VoxyConfig.CONFIG.fadeStyle > 0 ? Math.max(0.05f, Math.min(0.6f, VoxyConfig.CONFIG.fadeBand)) : 0.15f;
    }

    /** called by the LOD pipeline after it drew: depth texture in LOD projection space and the matrix to turn it back into camera relative positions */
    public static void publishLodDepth(int depthTex, int w, int h, Matrix4f mvp, boolean reverseZ, boolean zeroToOne) {
        lodFrame = frame;
        lodDepthTex = depthTex;
        lodW = w;
        lodH = h;
        lodReverse = reverseZ;
        lodZeroOne = zeroToOne;
        LOD_MVP.set(mvp);
    }

    /** Overworld effects with the Noviux cloud hook (replaces the registered overworld effects instance) */
    public static final class Effects extends DimensionSpecialEffects.OverworldEffects {
        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projectionMatrix) {
            try {
                //Noviux cloud mode: OFF never reaches here (the cloud status is set to OFF with it), BETTER = Better Clouds port, VANILLA = vanilla clouds out to the LOD distance
                if (VoxyConfig.CONFIG.cloudMode == CloudMode.BETTER.ordinal()
                        && me.cortex.voxy.forge.bc.BetterClouds.render(level, ticks, partialTick, poseStack, camX, camY, camZ, projectionMatrix)) {
                    return true;
                }
                return NoviuxClouds.render(level, ticks, partialTick, poseStack, camX, camY, camZ, projectionMatrix);
            } catch (Throwable t) {
                if (!failedOnce) {
                    failedOnce = true;
                    Logger.error("Noviux clouds failed, using vanilla clouds from now on", t);
                }
                broken = true;
                return false;
            }
        }

        /** Only one mod's effects count for a dimension: Novigen's light of the ice caves goes through these */
        @Override
        public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker, float skyLight, int pixelX, int pixelY, org.joml.Vector3f colors) {
            if (!novigenLight) return;
            try {
                novigen.client.NovigenClientApi.adjustLightmap(partialTicks, pixelX, pixelY, colors);
            } catch (LinkageError e) {//an older Novigen without this call
                novigenLight = false;
            }
        }
    }

    private static boolean novigenLight = net.minecraftforge.fml.ModList.get().isLoaded("novigen");
    private static boolean failedOnce, broken;
    private static int program, vao;
    private static boolean loggedFirst;

    private static final String VERT = """
            #version 460 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    private static final String FRAG = """
            #version 460 core
            layout(location = 0) uniform mat4 uInvVP;      //inverse(vanilla projection * view), camera relative
            layout(location = 1) uniform vec4 uCam;        //camera world xyz, scroll offset (blocks)
            layout(location = 2) uniform vec4 uCloud;      //y bottom, y top, max distance, fancy (1) / fast (0)
            layout(location = 3) uniform vec4 uColour;     //cloud rgb, alpha
            layout(location = 4) uniform mat4 uInvVPLod;   //inverse(LOD projection * view)
            layout(location = 5) uniform vec4 uLod;        //lod size / screen size (xy), use lod depth (z), reverse z (w)
            layout(location = 6) uniform vec4 uLod2;       //zero to one depth (x)
            layout(location = 7) uniform vec3 uOrg;        //where the eye really is, relative to the camera position: view bobbing moves the eye, the world (and so the clouds) must move with it
            layout(location = 8) uniform vec2 uFade;       //fade start (blocks, horizontal), vanilla far plane distance
            layout(binding = 0) uniform sampler2D uClouds;
            layout(binding = 1) uniform sampler2D uMainDepth;
            layout(binding = 2) uniform sampler2D uLodDepth;
            layout(location = 0) out vec4 outColour;

            ivec2 cloudSize;//textureSize(uClouds) once per pixel, not once per raymarch step

            bool filled(ivec2 c) {
                ivec2 m = ivec2(((c.x % cloudSize.x) + cloudSize.x) % cloudSize.x, ((c.y % cloudSize.y) + cloudSize.y) % cloudSize.y);
                return texelFetch(uClouds, m, 0).a > 0.05;
            }

            void main() {
                cloudSize = textureSize(uClouds, 0);
                vec2 screen = vec2(textureSize(uMainDepth, 0));
                vec2 ndc = gl_FragCoord.xy / screen * 2.0 - 1.0;
                vec4 a = uInvVP * vec4(ndc, -1.0, 1.0);
                vec4 b = uInvVP * vec4(ndc, 1.0, 1.0);
                vec3 dir = normalize(b.xyz / b.w - a.xyz / a.w);

                //distance of the nearest solid thing along this ray (vanilla terrain, entities and the LOD)
                float scene = 1.0e30;
                float dm = texelFetch(uMainDepth, ivec2(gl_FragCoord.xy), 0).r;
                if (dm < 1.0) {
                    vec4 p = uInvVP * vec4(ndc, dm * 2.0 - 1.0, 1.0);
                    scene = length(p.xyz / p.w - uOrg);
                    //the LOD blit writes the LOD into this depth buffer in the vanilla projection, clamped just below 1 beyond the vanilla far plane:
                    // such a pixel reads back as "something at the far plane" and cut the clouds off there. The LOD depth below has its real distance.
                    if (uLod.z > 0.5 && scene > 0.98 * uFade.y) scene = 1.0e30;
                }
                if (uLod.z > 0.5) {
                    float dl = texelFetch(uLodDepth, ivec2(gl_FragCoord.xy * uLod.xy), 0).r;
                    bool empty = uLod.w > 0.5 ? dl <= 0.0 : dl >= 1.0;
                    if (!empty) {
                        float z = uLod2.x > 0.5 ? dl : dl * 2.0 - 1.0;
                        vec4 p = uInvVPLod * vec4(ndc, z, 1.0);
                        scene = min(scene, length(p.xyz / p.w - uOrg));
                    }
                }

                //the clouds end where the LOD ends, measured horizontally like the LOD's own edge fade
                float horiz = max(length(dir.xz), 1.0e-4);
                float tLimit = uCloud.z / horiz;

                float yb = uCloud.x - (uCam.y + uOrg.y);
                float yt = uCloud.y - (uCam.y + uOrg.y);
                float t0, t1;
                if (abs(dir.y) < 1.0e-5) {
                    if (yb > 0.0 || yt < 0.0) discard;
                    t0 = 0.0; t1 = tLimit;
                } else {
                    float ta = yb / dir.y, tb = yt / dir.y;
                    t0 = max(min(ta, tb), 0.0);
                    t1 = max(ta, tb);
                }
                t1 = min(min(t1, tLimit), scene);
                if (uCloud.w < 0.5) t1 = t0;//fast clouds: a single flat layer
                if (t1 < t0 || t0 >= scene || t0 > tLimit) discard;

                //walk the 12 block cells the ray crosses inside the layer
                vec3 start = dir * t0;
                vec2 q = (uCam.xz + uOrg.xz + start.xz + vec2(uCam.w, 0.0)) / 12.0 + vec2(0.0, 0.33);
                vec2 d = dir.xz / 12.0;
                ivec2 c = ivec2(floor(q));
                ivec2 stp = ivec2(d.x >= 0.0 ? 1 : -1, d.y >= 0.0 ? 1 : -1);
                vec2 tDelta = vec2(abs(d.x) < 1.0e-9 ? 1.0e30 : abs(1.0 / d.x), abs(d.y) < 1.0e-9 ? 1.0e30 : abs(1.0 / d.y));
                vec2 frac = vec2(stp.x > 0 ? (float(c.x) + 1.0 - q.x) : (q.x - float(c.x)), stp.y > 0 ? (float(c.y) + 1.0 - q.y) : (q.y - float(c.y)));
                vec2 tMax = t0 + frac * tDelta;
                float tCur = t0;
                int axis = -1;//-1: entered through the top or bottom plane
                bool hit = false;
                for (int i = 0; i < 768; i++) {
                    if (tCur > t1) break;
                    if (filled(c)) { hit = true; break; }
                    if (uCloud.w < 0.5) break;
                    if (tMax.x < tMax.y) { tCur = tMax.x; tMax.x += tDelta.x; c.x += stp.x; axis = 0; }
                    else { tCur = tMax.y; tMax.y += tDelta.y; c.y += stp.y; axis = 1; }
                }
                if (!hit) discard;

                float shade = 1.0;
                if (uCloud.w > 0.5) {
                    if (axis == 0) shade = 0.9;
                    else if (axis == 1) shade = 0.8;
                    else shade = dir.y < 0.0 ? 0.7 : 1.0;//entered from below: underside, from above: top
                }
                float fade = 1.0 - smoothstep(uFade.x, uCloud.z, tCur * horiz);
                outColour = vec4(uColour.rgb * shade, uColour.a * fade);
            }
            """;

    private static int compile(int type, String src) {
        int s = GL20C.glCreateShader(type);
        GL20C.glShaderSource(s, src);
        GL20C.glCompileShader(s);
        if (GL20C.glGetShaderi(s, GL20C.GL_COMPILE_STATUS) == 0) {
            String log = GL20C.glGetShaderInfoLog(s);
            GL20C.glDeleteShader(s);
            throw new IllegalStateException("cloud shader compile failed: " + log);
        }
        return s;
    }

    private static void ensureProgram() {
        if (program != 0) return;
        int v = compile(GL20C.GL_VERTEX_SHADER, VERT), f = compile(GL20C.GL_FRAGMENT_SHADER, FRAG);
        int p = GL20C.glCreateProgram();
        GL20C.glAttachShader(p, v);
        GL20C.glAttachShader(p, f);
        GL20C.glLinkProgram(p);
        if (GL20C.glGetProgrami(p, GL20C.GL_LINK_STATUS) == 0) {
            throw new IllegalStateException("cloud program link failed: " + GL20C.glGetProgramInfoLog(p));
        }
        GL20C.glDeleteShader(v);
        GL20C.glDeleteShader(f);
        program = p;
        vao = GL45C.glCreateVertexArrays();
    }

    private static boolean render(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projection) {
        if (broken || VoxyConfig.CONFIG.cloudMode == CloudMode.OFF.ordinal() || !VoxyConfig.CONFIG.isRenderingEnabled()) return false;
        var mc = Minecraft.getInstance();
        if (mc.options.getCloudsType() == CloudStatus.OFF) return false;
        //a shader pack draws (or removes) the clouds itself
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled()) return false;
        if (me.cortex.voxy.commonImpl.VoxyCommon.getInstance() == null) return false;
        if (RenderHolder.INSTANCE.voxy$getRenderSystem() == null) return false;
        float h = cloudHeight(level);
        if (Float.isNaN(h)) return false;

        ensureProgram();
        var target = mc.getMainRenderTarget();
        int mainDepth = target.getDepthTextureId();
        if (mainDepth == 0) return false;
        int cloudsTexId = mc.getTextureManager().getTexture(new ResourceLocation("textures/environment/clouds.png")).getId();
        var col = level.getCloudColor(partialTick);
        boolean fancy = mc.options.getCloudsType() == CloudStatus.FANCY;
        boolean haveLod = lodFrame == frame && lodDepthTex != 0;
        //covers every normal chunk and every LOD and fades out over the LOD's own fade band, ending at the LOD edge
        float maxDist = cloudLimitBlocks();
        float fadeStart = maxDist * (1f - cloudFadeBand());

        Matrix4f view = new Matrix4f(poseStack.last().pose());
        Matrix4f invVp = new Matrix4f(projection).mul(view).invert();
        Matrix4f invLod = haveLod ? new Matrix4f(LOD_MVP).invert() : new Matrix4f();

        var guard = GlStateGuard.capture();
        try {
            GL20C.glUseProgram(program);
            GL30C.glBindVertexArray(vao);
            float[] m = new float[16];
            invVp.get(m);
            GL20C.glUniformMatrix4fv(0, false, m);
            GL20C.glUniform4f(1, (float) camX, (float) camY, (float) camZ, (ticks + partialTick) * 0.03f);
            float y0 = h + 0.33f;
            GL20C.glUniform4f(2, y0, y0 + 4.0f, maxDist, fancy ? 1f : 0f);
            GL20C.glUniform4f(3, (float) col.x, (float) col.y, (float) col.z, 0.8f);
            invLod.get(m);
            GL20C.glUniformMatrix4fv(4, false, m);
            GL20C.glUniform4f(5, haveLod ? (float) lodW / target.width : 1f, haveLod ? (float) lodH / target.height : 1f, haveLod ? 1f : 0f, lodReverse ? 1f : 0f);
            GL20C.glUniform4f(6, lodZeroOne ? 1f : 0f, 0, 0, 0);
            GL20C.glUniform2f(8, fadeStart, mc.gameRenderer.getDepthFar());
            {//the eye position relative to the camera (view bobbing moves it, and the world with it)
                //the eye is where every view ray starts: the point that projects to clip (0,0,1,0). Right for bobbing in the view matrix and in the projection (1.20.1 puts it there)
                var eyeH = new org.joml.Matrix4d(projection).mul(new org.joml.Matrix4d(view)).invert().transform(new org.joml.Vector4d(0, 0, 1, 0));
                double iw = Math.abs(eyeH.w) > 1.0e-12 ? 1.0 / eyeH.w : 0.0;
                GL20C.glUniform3f(7, (float) (eyeH.x * iw), (float) (eyeH.y * iw), (float) (eyeH.z * iw));
            }
            GL45C.glBindSampler(0, 0);
            GL45C.glBindSampler(1, 0);
            GL45C.glBindSampler(2, 0);
            GL45C.glBindTextureUnit(0, cloudsTexId);
            GL45C.glBindTextureUnit(1, mainDepth);
            GL45C.glBindTextureUnit(2, haveLod ? lodDepthTex : mainDepth);
            //the main depth texture is both attached as the framebuffer depth and read here: depth test and depth writes are off, so nothing is written to it
            GL11C.glDisable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthMask(false);
            GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            GL11C.glEnable(GL11C.GL_BLEND);
            GL20C.glBlendFuncSeparate(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE_MINUS_SRC_ALPHA, GL11C.GL_ZERO, GL11C.GL_ONE);
            GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 3);
        } finally {
            guard.restore();
        }
        if (!loggedFirst) {
            loggedFirst = true;
            Logger.info("noviux clouds: drawing (height " + h + ", max distance " + maxDist + ", " + (fancy ? "fancy" : "fast") + ", LOD depth " + (haveLod ? "yes" : "no") + ")");
        }
        return true;
    }
}
