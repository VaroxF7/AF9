package me.cortex.voxy.forge;

import com.mojang.blaze3d.vertex.PoseStack;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL45C;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws the beams of the beacons {@link NoviuxBeacons} knows, wherever vanilla does not draw them, out to the LOD distance.
 *
 * Like {@link NoviuxClouds} it has its own program: the vanilla projection would clip a beam at its far plane (about 4 render distances) and its depth
 * buffer cannot sort anything against the LOD terrain beyond that. The beam is projected with the game's x, y, w (so it sits exactly in the world, view
 * bobbing included) with z fixed at 0 (no far plane), and every pixel is compared by distance with the vanilla depth and the LOD depth: mountains hide it.
 * With a shader pack the beams go through the game's beacon render type instead, so the pack shades them; they then end at the vanilla far plane.
 */
public final class NoviuxBeaconRender {
    private NoviuxBeaconRender() {}

    /** vanilla draws a loaded beacon's beam within this horizontal distance */
    private static final double VANILLA_RANGE = 256.0;

    /** a beam to draw: beacon, its block position relative to the camera, horizontal distance, width factor */
    private record Beam(NoviuxBeacons.Beacon beacon, double x, double y, double z, double dist, float scale) {}

    private static int program, vao;
    private static boolean broken, loggedFirst;

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && stage != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        if (broken || !VoxyConfig.CONFIG.beaconBeams || !VoxyConfig.CONFIG.isRenderingEnabled()) return;
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive()) return;
        boolean pack = me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled();
        //own program: after the clouds; shader pack: among the block entities, where vanilla draws beams
        if (stage != (pack ? RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        var mc = Minecraft.getInstance();
        var cl = mc.level;
        if (cl == null) return;
        try {
            var cam = event.getCamera().getPosition();
            var beams = collect(cl, cam);
            if (beams.isEmpty()) return;
            if (pack) drawWithPack(event.getPoseStack(), mc, cl, beams, event.getPartialTick());
            else draw(event.getPoseStack(), event.getProjectionMatrix(), mc, cl, beams, event.getPartialTick());
        } catch (Throwable t) {
            broken = true;
            Logger.error("noviux beacon beams failed, off until the game is restarted", t);
        }
    }

    private static List<Beam> collect(ClientLevel cl, Vec3 cam) {
        var out = new ArrayList<Beam>();
        float limit = NoviuxClouds.cloudLimitBlocks();
        for (var b : NoviuxBeacons.beacons(cl)) {
            var pos = BlockPos.of(b.pos());
            double x = pos.getX() - cam.x, y = pos.getY() - cam.y, z = pos.getZ() - cam.z;
            double dist = Math.sqrt((x + 0.5) * (x + 0.5) + (z + 0.5) * (z + 0.5));
            if (dist > limit) continue;
            if (dist < VANILLA_RANGE) {
                var chunk = cl.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
                if (chunk != null && chunk.getBlockEntity(pos) != null) continue;//vanilla draws this one
            }
            //widened with distance so it stays visible and does not alias (like Distant Horizons)
            float scale = (float) Mth.clamp(Math.sqrt(dist * dist + y * y) / 160.0, 1.0, 64.0);
            out.add(new Beam(b, x, y, z, dist, scale));
        }
        out.sort(Comparator.comparingDouble(Beam::dist).reversed());//far to near, they blend
        return out;
    }

    private static void drawWithPack(PoseStack pose, Minecraft mc, ClientLevel cl, List<Beam> beams, float partial) {
        var bufs = mc.renderBuffers().bufferSource();
        long time = cl.getGameTime();
        for (var beam : beams) {
            var b = beam.beacon();
            pose.pushPose();
            pose.translate(beam.x(), beam.y(), beam.z());
            int y = 0;
            for (int i = 0; i < b.heights().length; i++) {
                boolean last = i == b.heights().length - 1;
                BeaconRenderer.renderBeaconBeam(pose, bufs, BeaconRenderer.BEAM_LOCATION, partial, 1.0f, time, y,
                        last ? BeaconRenderer.MAX_RENDER_Y : b.heights()[i], b.colors()[i], 0.2f * beam.scale(), 0.25f * beam.scale());
                y += b.heights()[i];
            }
            pose.popPose();
        }
        bufs.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, false));
        bufs.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, true));
    }

    private static final String VERT = """
            #version 460 core
            layout(location = 0) uniform mat4 uViewProj;   //vanilla projection * view, camera relative
            layout(location = 1) uniform vec4 uBase;       //beam axis x, y of the section bottom, axis z (camera relative), section height
            layout(location = 2) uniform vec4 uShape;      //corner radius, angle, v at the bottom, v per block
            out vec3 vPos;
            out vec2 vUv;
            void main() {
                //4 side faces of 2 triangles, wound counter clockwise seen from outside
                const ivec2 corner[6] = ivec2[6](ivec2(0, 0), ivec2(1, 1), ivec2(1, 0), ivec2(0, 0), ivec2(0, 1), ivec2(1, 1));
                ivec2 c = corner[gl_VertexID % 6];
                float a = uShape.y + float(gl_VertexID / 6 + c.x) * 1.5707963;
                float h = float(c.y) * uBase.w;
                vPos = uBase.xyz + vec3(cos(a) * uShape.x, h, sin(a) * uShape.x);
                vUv = vec2(float(c.x), uShape.z + h * uShape.w);
                vec4 p = uViewProj * vec4(vPos, 1.0);
                gl_Position = vec4(p.xy, 0.0, p.w);//no near or far clipping by depth: the fragment shader sorts by distance
            }
            """;

    private static final String FRAG = """
            #version 460 core
            layout(location = 3) uniform vec4 uColour;
            layout(location = 4) uniform mat4 uInvVP;      //inverse(vanilla projection * view), camera relative
            layout(location = 5) uniform mat4 uInvVPLod;   //inverse(LOD projection * view)
            layout(location = 6) uniform vec4 uLod;        //lod size / screen size (xy), use lod depth (z), reverse z (w)
            layout(location = 7) uniform vec4 uOrg;        //eye relative to the camera position (xyz), zero to one LOD depth (w)
            layout(location = 8) uniform vec3 uFade;       //fade start, end (blocks, horizontal), vanilla far plane distance
            layout(binding = 0) uniform sampler2D uBeam;
            layout(binding = 1) uniform sampler2D uMainDepth;
            layout(binding = 2) uniform sampler2D uLodDepth;
            in vec3 vPos;
            in vec2 vUv;
            layout(location = 0) out vec4 outColour;
            void main() {
                vec2 ndc = gl_FragCoord.xy / vec2(textureSize(uMainDepth, 0)) * 2.0 - 1.0;
                //distance of the nearest solid thing along this pixel's ray (the same test as NoviuxClouds)
                float scene = 1.0e30;
                float dm = texelFetch(uMainDepth, ivec2(gl_FragCoord.xy), 0).r;
                if (dm < 1.0) {
                    vec4 p = uInvVP * vec4(ndc, dm * 2.0 - 1.0, 1.0);
                    scene = length(p.xyz / p.w - uOrg.xyz);
                    //LOD pixels beyond the vanilla far plane are clamped onto it in this buffer: their real distance is in the LOD depth
                    if (uLod.z > 0.5 && scene > 0.98 * uFade.z) scene = 1.0e30;
                }
                if (uLod.z > 0.5) {
                    float dl = texelFetch(uLodDepth, ivec2(gl_FragCoord.xy * uLod.xy), 0).r;
                    bool empty = uLod.w > 0.5 ? dl <= 0.0 : dl >= 1.0;
                    if (!empty) {
                        float z = uOrg.w > 0.5 ? dl : dl * 2.0 - 1.0;
                        vec4 p = uInvVPLod * vec4(ndc, z, 1.0);
                        scene = min(scene, length(p.xyz / p.w - uOrg.xyz));
                    }
                }
                float dist = length(vPos - uOrg.xyz);
                if (scene < dist - (0.5 + dist * 0.002)) discard;
                float fade = 1.0 - smoothstep(uFade.x, uFade.y, length(vPos.xz));
                vec4 colour = textureLod(uBeam, vec2(vUv.x, fract(vUv.y)), 0.0) * uColour;
                outColour = vec4(colour.rgb, colour.a * fade);
            }
            """;

    private static int compile(int type, String src) {
        int s = GL20C.glCreateShader(type);
        GL20C.glShaderSource(s, src);
        GL20C.glCompileShader(s);
        if (GL20C.glGetShaderi(s, GL20C.GL_COMPILE_STATUS) == 0) {
            String log = GL20C.glGetShaderInfoLog(s);
            GL20C.glDeleteShader(s);
            throw new IllegalStateException("beacon shader compile failed: " + log);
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
            throw new IllegalStateException("beacon program link failed: " + GL20C.glGetProgramInfoLog(p));
        }
        GL20C.glDeleteShader(v);
        GL20C.glDeleteShader(f);
        program = p;
        vao = GL45C.glCreateVertexArrays();
    }

    private static void draw(PoseStack poseStack, Matrix4f projection, Minecraft mc, ClientLevel level, List<Beam> beams, float partial) {
        var target = mc.getMainRenderTarget();
        int mainDepth = target.getDepthTextureId();
        if (mainDepth == 0) return;
        int beamTex = mc.getTextureManager().getTexture(BeaconRenderer.BEAM_LOCATION).getId();
        boolean haveLod = NoviuxClouds.lodAvailable();
        float limit = NoviuxClouds.cloudLimitBlocks();

        Matrix4f view = new Matrix4f(poseStack.last().pose());
        Matrix4f viewProj = new Matrix4f(projection).mul(view);
        Matrix4f invVp = new Matrix4f(viewProj).invert();
        Matrix4f invLod = haveLod ? new Matrix4f(NoviuxClouds.lodMvp()).invert() : new Matrix4f();
        //the eye is where every view ray starts (view bobbing moves it): the point that projects to clip (0,0,1,0)
        var eye = new org.joml.Matrix4d(projection).mul(new org.joml.Matrix4d(view)).invert().transform(new org.joml.Vector4d(0, 0, 1, 0));
        double iw = Math.abs(eye.w) > 1.0e-12 ? 1.0 / eye.w : 0.0;

        //vanilla's beam animation
        float time = Math.floorMod(level.getGameTime(), 40L) + partial;
        float scroll = Mth.frac(-time * 0.2f - Mth.floor(-time * 0.1f));
        float spin = (float) Math.toRadians(time * 2.25f - 45.0f);

        ensureProgram();
        var guard = GlStateGuard.capture();
        try {
            GL20C.glUseProgram(program);
            GL30C.glBindVertexArray(vao);
            float[] m = new float[16];
            GL20C.glUniformMatrix4fv(0, false, viewProj.get(m));
            GL20C.glUniformMatrix4fv(4, false, invVp.get(m));
            GL20C.glUniformMatrix4fv(5, false, invLod.get(m));
            GL20C.glUniform4f(6, haveLod ? (float) NoviuxClouds.lodWidth() / target.width : 1f, haveLod ? (float) NoviuxClouds.lodHeight() / target.height : 1f,
                    haveLod ? 1f : 0f, NoviuxClouds.lodReverse() ? 1f : 0f);
            GL20C.glUniform4f(7, (float) (eye.x * iw), (float) (eye.y * iw), (float) (eye.z * iw), NoviuxClouds.lodZeroOne() ? 1f : 0f);
            GL20C.glUniform3f(8, limit * 0.9f, limit, mc.gameRenderer.getDepthFar());
            GL45C.glBindSampler(0, 0);
            GL45C.glBindSampler(1, 0);
            GL45C.glBindSampler(2, 0);
            GL45C.glBindTextureUnit(0, beamTex);
            GL45C.glBindTextureUnit(1, mainDepth);
            GL45C.glBindTextureUnit(2, haveLod ? NoviuxClouds.lodDepthTex() : mainDepth);
            //the main depth texture is read here: depth test and depth writes are off, so nothing is written to it
            GL11C.glDisable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthMask(false);
            GL11C.glEnable(GL11C.GL_CULL_FACE);
            GL11C.glCullFace(GL11C.GL_BACK);
            GL11C.glFrontFace(GL11C.GL_CCW);
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            GL11C.glEnable(GL11C.GL_BLEND);
            GL20C.glBlendEquationSeparate(GL14C.GL_FUNC_ADD, GL14C.GL_FUNC_ADD);
            GL14C.glBlendFuncSeparate(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE_MINUS_SRC_ALPHA, GL11C.GL_ZERO, GL11C.GL_ONE);

            for (var beam : beams) {
                var b = beam.beacon();
                float core = 0.2f * beam.scale(), glow = 0.25f * beam.scale();
                int y = 0;
                for (int i = 0; i < b.heights().length; i++) {
                    int height = i == b.heights().length - 1 ? BeaconRenderer.MAX_RENDER_Y : b.heights()[i];
                    float[] c = b.colors()[i];
                    GL20C.glUniform4f(1, (float) (beam.x() + 0.5), (float) (beam.y() + y), (float) (beam.z() + 0.5), height);
                    //the spinning solid core, then the faint square glow around it
                    GL20C.glUniform4f(2, core, spin, scroll - 1.0f, 0.5f / core);
                    GL20C.glUniform4f(3, c[0], c[1], c[2], 1.0f);
                    GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 24);
                    GL20C.glUniform4f(2, glow * 1.41421356f, 0.78539816f, scroll - 1.0f, 1.0f);
                    GL20C.glUniform4f(3, c[0], c[1], c[2], 0.125f);
                    GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 24);
                    y += b.heights()[i];
                }
            }
        } finally {
            guard.restore();
        }
        if (!loggedFirst) {
            loggedFirst = true;
            Logger.info("noviux beacons: drawing " + beams.size() + " distant beam(s), LOD depth " + (haveLod ? "yes" : "no"));
        }
    }
}
