package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GL45C;

/**
 * Noviux saturation boost for the normal (no shader pack) game: one cheap full screen pass at the end of the level render. Purely cosmetic and client only.
 * Off while a shader pack is active, and when the saturation is 100% (no pass, no copy).
 * Normally an 8x8 compute pass that rewrites the main colour texture in place (imageLoad/imageStore, no copy). That needs the texture to be GL_RGBA8 (the
 * image format below); when another mod gave the main target a different format the old path runs: full screen copy + draw.
 */
public final class SaturationPass {
    private SaturationPass() {}

    private static final String VERT = "#version 330 core\n"
            + "void main() {\n"
            + "    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);\n"
            + "    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
            + "}\n";

    private static final String FRAG = "#version 330 core\n"
            + "uniform sampler2D colourTex;\n"
            + "uniform float saturation;\n"
            + "out vec4 outColour;\n"
            + "void main() {\n"
            + "    ivec2 p = ivec2(gl_FragCoord.xy);\n"
            + "    vec4 c = texelFetch(colourTex, p, 0);\n"
            + "    float luma = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    c.rgb = clamp(mix(vec3(luma), c.rgb, saturation), 0.0, 1.0);\n"
            + "    outColour = c;\n"
            + "}\n";

    private static final String COMP = "#version 430 core\n"
            + "layout(local_size_x = 8, local_size_y = 8) in;\n"
            + "layout(binding = 0, rgba8) uniform restrict image2D colourImg;\n"
            + "layout(location = 0) uniform float saturation;\n"
            + "layout(location = 1) uniform ivec2 size;\n"
            + "void main() {\n"
            + "    ivec2 p = ivec2(gl_GlobalInvocationID.xy);\n"
            + "    if (any(greaterThanEqual(p, size))) return;\n"
            + "    vec4 c = imageLoad(colourImg, p);\n"
            + "    float luma = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    c.rgb = clamp(mix(vec3(luma), c.rgb, saturation), 0.0, 1.0);\n"
            + "    imageStore(colourImg, p, c);\n"
            + "}\n";

    private static int program, vao, scratchTex, scratchW, scratchH;
    private static int uColour, uSaturation;
    private static boolean failed;
    private static int computeProgram;
    private static boolean computeFailed;
    /** main colour texture whose format was checked, and whether it is GL_RGBA8 */
    private static int checkedTex = -1, checkedW, checkedH;
    private static boolean checkedRgba8;

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || failed) return;
        var cfg = VoxyConfig.CONFIG;
        float sat = Math.max(0f, Math.min(3f, cfg.saturationPercent / 100f));
        if (Math.abs(sat - 1f) <= 0.004f) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive() || me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled()) return;
        var target = mc.getMainRenderTarget();
        int w = target.width, h = target.height;
        if (w <= 0 || h <= 0) return;

        GlStateGuard guard = null;
        try {
            guard = GlStateGuard.capture();
            if (runCompute(target.getColorTextureId(), w, h, sat)) return;
            if (program == 0) init();
            if (scratchTex == 0 || scratchW != w || scratchH != h) {
                if (scratchTex != 0) GL11C.glDeleteTextures(scratchTex);
                scratchTex = GL45C.glCreateTextures(GL11C.GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(scratchTex, 1, GL11C.GL_RGBA8, w, h);
                GL45C.glTextureParameteri(scratchTex, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
                GL45C.glTextureParameteri(scratchTex, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
                scratchW = w;
                scratchH = h;
            }
            //the shader cannot read the texture it writes: copy the finished colour first
            GL43C.glCopyImageSubData(target.getColorTextureId(), GL11C.GL_TEXTURE_2D, 0, 0, 0, 0, scratchTex, GL11C.GL_TEXTURE_2D, 0, 0, 0, 0, w, h, 1);

            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, target.frameBufferId);
            GL11C.glViewport(0, 0, w, h);
            GL11C.glDisable(GL11C.GL_BLEND);
            GL11C.glDisable(GL11C.GL_DEPTH_TEST);
            GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            GL11C.glDepthMask(false);
            GL11C.glColorMask(true, true, true, true);
            GL20C.glUseProgram(program);
            GL33C.glBindSampler(0, 0);
            GL45C.glBindTextureUnit(0, scratchTex);
            GL20C.glUniform1i(uColour, 0);
            GL20C.glUniform1f(uSaturation, sat);
            GL30C.glBindVertexArray(vao);
            GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 3);
        } catch (Throwable t) {
            failed = true;
            Logger.error("Noviux saturation pass failed, disabled until restart", t);
        } finally {
            if (guard != null) {
                try { guard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
            }
        }
    }

    /** in place compute path; false: not usable here (format, driver), the caller draws the old way */
    private static boolean runCompute(int colourTex, int w, int h, float sat) {
        if (computeFailed || colourTex <= 0) return false;
        if (colourTex != checkedTex || w != checkedW || h != checkedH) {
            //once per (re)created target: the image unit format must match the texture's internal format
            int fmt = GL45C.glGetTextureLevelParameteri(colourTex, 0, GL11C.GL_TEXTURE_INTERNAL_FORMAT);
            checkedRgba8 = fmt == GL11C.GL_RGBA8;
            checkedTex = colourTex;
            checkedW = w;
            checkedH = h;
            if (!checkedRgba8) Logger.info("noviux saturation: main colour format 0x" + Integer.toHexString(fmt) + " is not RGBA8, using the copy + draw path");
        }
        if (!checkedRgba8) return false;
        try {
            if (computeProgram == 0) computeProgram = initCompute();
        } catch (Throwable t) {
            computeFailed = true;
            Logger.error("Noviux saturation compute path unavailable, using the copy + draw path", t);
            return false;
        }
        GL20C.glUseProgram(computeProgram);
        GL20C.glUniform1f(0, sat);
        GL20C.glUniform2i(1, w, h);
        org.lwjgl.opengl.GL42C.glBindImageTexture(0, colourTex, 0, false, 0, GL20C.GL_READ_WRITE, GL11C.GL_RGBA8);
        GL43C.glDispatchCompute((w + 7) / 8, (h + 7) / 8, 1);
        //everything after reads the colour texture as a texture, framebuffer, blit or read back
        org.lwjgl.opengl.GL42C.glMemoryBarrier(org.lwjgl.opengl.GL42C.GL_TEXTURE_FETCH_BARRIER_BIT | org.lwjgl.opengl.GL42C.GL_FRAMEBUFFER_BARRIER_BIT
                | org.lwjgl.opengl.GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT | org.lwjgl.opengl.GL42C.GL_PIXEL_BUFFER_BARRIER_BIT | org.lwjgl.opengl.GL42C.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);
        org.lwjgl.opengl.GL42C.glBindImageTexture(0, 0, 0, false, 0, GL20C.GL_READ_ONLY, GL11C.GL_RGBA8);
        return true;
    }

    private static int initCompute() {
        int cs = compile(GL43C.GL_COMPUTE_SHADER, COMP);
        int p = GL20C.glCreateProgram();
        GL20C.glAttachShader(p, cs);
        GL20C.glLinkProgram(p);
        GL20C.glDeleteShader(cs);
        if (GL20C.glGetProgrami(p, GL20C.GL_LINK_STATUS) == 0) {
            String log = GL20C.glGetProgramInfoLog(p);
            GL20C.glDeleteProgram(p);
            throw new IllegalStateException("saturation compute link: " + log);
        }
        return p;
    }

    private static void init() {
        int vs = compile(GL20C.GL_VERTEX_SHADER, VERT);
        int fs = compile(GL20C.GL_FRAGMENT_SHADER, FRAG);
        int p = GL20C.glCreateProgram();
        GL20C.glAttachShader(p, vs);
        GL20C.glAttachShader(p, fs);
        GL20C.glLinkProgram(p);
        if (GL20C.glGetProgrami(p, GL20C.GL_LINK_STATUS) == 0) throw new IllegalStateException("saturation link: " + GL20C.glGetProgramInfoLog(p));
        GL20C.glDeleteShader(vs);
        GL20C.glDeleteShader(fs);
        uColour = GL20C.glGetUniformLocation(p, "colourTex");
        uSaturation = GL20C.glGetUniformLocation(p, "saturation");
        vao = GL45C.glCreateVertexArrays();
        program = p;
    }

    private static int compile(int type, String src) {
        int s = GL20C.glCreateShader(type);
        GL20C.glShaderSource(s, src);
        GL20C.glCompileShader(s);
        if (GL20C.glGetShaderi(s, GL20C.GL_COMPILE_STATUS) == 0) throw new IllegalStateException("saturation shader: " + GL20C.glGetShaderInfoLog(s));
        return s;
    }
}
