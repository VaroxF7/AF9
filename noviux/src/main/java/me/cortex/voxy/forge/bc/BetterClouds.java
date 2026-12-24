package me.cortex.voxy.forge.bc;

// Noviux: port of the Better Clouds 1.20.1 renderer (Qendolin, MPL-2.0, https://github.com/Qendolin/better-clouds) to Forge 1.20.1 / Mojang names, drawn with raw GL
// inside Noviux's GL state guard. Local use only. Differences: no Iris/Sodium Extra/DH compat and no telemetry; the LOD depth buffer of Noviux plays the role of
// the Distant Horizons depth; the clouds use their own projection (large far plane) so they reach out past the vanilla far plane; depth is compared in linear space.

import com.mojang.blaze3d.vertex.PoseStack;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.forge.GlStateGuard;
import me.cortex.voxy.forge.NoviuxClouds;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GL45C;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class BetterClouds {
    private BetterClouds() {}

    private static final ResourceLocation NOISE_TEXTURE = new ResourceLocation("voxy", "textures/environment/cloud_noise_rgb.png");
    private static final ResourceLocation LIGHTING_TEXTURE = new ResourceLocation("voxy", "textures/environment/cloud_light_gradient.png");

    // default preset of Better Clouds
    private static final float SUN_PATH_ANGLE = 0f;
    private static final int SUNRISE_START = -785, SUNRISE_END = 1163, SUNSET_START = 10837, SUNSET_END = 12785;
    private static final float DAY_BRIGHTNESS = 1f, NIGHT_BRIGHTNESS = 1f, GAMMA = 1f, SATURATION = 1f;
    private static final float OPACITY_FACTOR = 1f, OPACITY_EXPONENT = 1.5f;
    private static final float WIND_EFFECT = 1f, WIND_SPEED = 1f, COLOR_VARIATION = 1f, SCALE_FALLOFF_MIN = 0.25f;
    private static final float SIZE_XZ = 16f, SIZE_Y = 8f;

    private static final boolean LAB_NO_CLOUDS = Boolean.getBoolean("noviux.lab.noClouds");
    private static boolean broken, loggedFirst, loggedBob;
    /** ring 0 reaches out to RING0 blocks, every further ring doubles its radius, cloud size and grid spacing (far clouds are a few pixels anyway; keeps the cloud count and the buffers small out to the LOD distance) */
    private static BcGenerator[] generators = new BcGenerator[0];
    private static final int RING0 = 2560;
    private static boolean generatorFancy;
    private static int generatorDistance = -1;
    private static int generatorEdge = -1;//fade edge compiled into the coverage shader (follows the LOD fade band setting)

    private static int coverageProgram, shadingProgram, depthProgram;
    private static int cubeVao, cubeVbo;
    private static int fbo, dataTex, coverageTex, coverageDepthView, fboW, fboH;
    private static final Map<String, Integer> UNIFORMS = new HashMap<>();

    private static final Matrix4f MVP = new Matrix4f(), MV = new Matrix4f(), P = new Matrix4f(), ROT_PROJ = new Matrix4f(), TEMP = new Matrix4f();
    private static final Vector3f TEMP_VEC = new Vector3f();
    private static final Vector3d CAM = new Vector3d();
    private static final float[] M16 = new float[16];

    /** @return true if the clouds were handled (drawn or deliberately skipped), false to let the other cloud code run */
    public static boolean render(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projection) {
        if (LAB_NO_CLOUDS) return true;//profiling switch (-Dnoviux.lab.noClouds=true): draw no clouds at all
        if (broken) return false;
        var mc = Minecraft.getInstance();
        if (mc.options.getCloudsType() == CloudStatus.OFF) return false;
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled()) return false;//the pack draws (or removes) the clouds itself
        try {
            if (mc.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE) return true;//no clouds seen from under water
            if (!ensureResources(mc)) return false;
            draw(mc, level, ticks, partialTick, poseStack, camX, camY, camZ, projection);
            if (!loggedFirst) {
                loggedFirst = true;
                Logger.info("noviux better clouds: drawing, range " + generatorDistance + " blocks, " + (generatorFancy ? "fancy" : "fast"));
            }
            return true;
        } catch (Throwable t) {
            broken = true;
            Logger.error("Noviux Better Clouds failed, falling back to the other cloud renderer", t);
            return false;
        }
    }

    /** the vanilla resource reload or a settings change that needs new shaders/textures */
    public static void invalidate() {
        shutdown();
        broken = false;
        loggedFirst = false;
        loggedBob = false;
    }

    public static void shutdown() {
        closeGenerators();
        if (coverageProgram != 0) GL20C.glDeleteProgram(coverageProgram);
        if (shadingProgram != 0) GL20C.glDeleteProgram(shadingProgram);
        if (depthProgram != 0) GL20C.glDeleteProgram(depthProgram);
        coverageProgram = shadingProgram = depthProgram = 0;
        if (cubeVao != 0) GL30C.glDeleteVertexArrays(cubeVao);
        if (cubeVbo != 0) GL15C.glDeleteBuffers(cubeVbo);
        cubeVao = cubeVbo = 0;
        deleteFramebuffer();
        UNIFORMS.clear();
        generatorDistance = -1;
    }

    private static void deleteFramebuffer() {
        if (fbo != 0) GL30C.glDeleteFramebuffers(fbo);
        if (dataTex != 0) GL11C.glDeleteTextures(dataTex);
        if (coverageTex != 0) GL11C.glDeleteTextures(coverageTex);
        if (coverageDepthView != 0) GL11C.glDeleteTextures(coverageDepthView);
        fbo = dataTex = coverageTex = coverageDepthView = 0;
        fboW = fboH = 0;
    }

    // ------------------------------------------------------------------ resources
    private static int blockDistance(Minecraft mc) {
        //always covers every normal chunk and every LOD and ends at the LOD edge (NoviuxClouds.cloudLimitBlocks), fading over the LOD's own fade band
        // (no range slider: the cloud mode option decides what is drawn; the rings keep the cost of the far part small)
        return Mth.clamp((int) NoviuxClouds.cloudLimitBlocks(), 768, 16384);
    }

    /** blocks over which the clouds fade out before the edge (compiled into the coverage shader) */
    private static int fadeEdge(int distance) {
        return (int) (NoviuxClouds.cloudFadeBand() * distance);
    }

    private static int ringCount(int distance) {
        return distance > RING0 * 2 ? 3 : distance > RING0 ? 2 : 1;
    }

    private static void closeGenerators() {
        for (var g : generators) if (g != null) g.close();
        generators = new BcGenerator[0];
    }

    private static void rebuildGenerators(Minecraft mc, boolean fancy) {
        closeGenerators();
        int n = ringCount(blockDistance(mc));
        generators = new BcGenerator[n];
        for (int i = 0; i < n; i++) {
            generators[i] = new BcGenerator();
            generators[i].allocate(ringConfig(mc, i), fancy);
        }
        generatorFancy = fancy;
        generatorDistance = blockDistance(mc);
    }

    private static boolean ensureResources(Minecraft mc) {
        if (coverageProgram == 0) {
            try {
                loadShaders();
            } catch (Exception e) {
                broken = true;
                Logger.error("Noviux Better Clouds shaders failed to compile, using the other cloud renderer", e);
                shutdown();
                broken = true;
                return false;
            }
            buildCube();
        }
        boolean fancy = mc.options.getCloudsType() == CloudStatus.FANCY;
        int distance = blockDistance(mc);
        if (generators.length == 0) {
            rebuildGenerators(mc, fancy);
        }
        return true;
    }

    /** generator settings of ring i (0 = the inner ring): outer radius, doubled spacing and cube size per ring */
    private static BcGenerator.Config ringConfig(Minecraft mc, int i) {
        int distance = blockDistance(mc);
        int n = ringCount(distance);
        var c = new BcGenerator.Config();
        int scale = 1 << i;
        c.blockDistance = i == n - 1 ? distance : RING0 << i;
        c.innerDistance = i == 0 ? 0 : RING0 << (i - 1);
        c.spacing = c.spacing * scale;
        c.sizeXZ = SIZE_XZ * scale;
        c.sizeY = SIZE_Y * scale;
        return c;
    }

    private static BcGenerator.Config config(Minecraft mc) {
        var c = new BcGenerator.Config();
        c.blockDistance = blockDistance(mc);
        c.sizeXZ = SIZE_XZ;
        c.sizeY = SIZE_Y;
        return c;
    }

    private static String loadText(String name) throws java.io.IOException {
        try (InputStream in = BetterClouds.class.getResourceAsStream("/assets/voxy/betterclouds/" + name)) {
            if (in == null) throw new java.io.FileNotFoundException(name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }

    private static int compile(int type, String name, Map<String, String> defs) throws java.io.IOException {
        String src = loadText(name);
        for (var e : defs.entrySet()) src = src.replace(e.getKey(), e.getValue());
        int id = GL20C.glCreateShader(type);
        GL20C.glShaderSource(id, src);
        GL20C.glCompileShader(id);
        if (GL20C.glGetShaderi(id, GL20C.GL_COMPILE_STATUS) == 0) {
            String log = GL20C.glGetShaderInfoLog(id, 32768);
            GL20C.glDeleteShader(id);
            throw new IllegalStateException("Couldn't compile " + name + ": " + log);
        }
        return id;
    }

    private static int link(String vsh, String fsh, Map<String, String> defs) throws java.io.IOException {
        int v = compile(GL20C.GL_VERTEX_SHADER, vsh, defs), f = compile(GL20C.GL_FRAGMENT_SHADER, fsh, defs);
        int p = GL20C.glCreateProgram();
        GL20C.glAttachShader(p, v);
        GL20C.glAttachShader(p, f);
        GL20C.glLinkProgram(p);
        GL20C.glDeleteShader(v);
        GL20C.glDeleteShader(f);
        if (GL20C.glGetProgrami(p, GL20C.GL_LINK_STATUS) == 0) {
            throw new IllegalStateException("Failed to link " + vsh + ": " + GL20C.glGetProgramInfoLog(p));
        }
        return p;
    }

    private static void loadShaders() throws java.io.IOException {
        var mc = Minecraft.getInstance();
        int edgeFade = fadeEdge(blockDistance(mc));
        generatorEdge = edgeFade;
        depthProgram = link("betterclouds_depth.vsh", "betterclouds_depth.fsh", Map.of());
        coverageProgram = link("betterclouds_coverage.vsh", "betterclouds_coverage.fsh", Map.of(
                "_SIZE_XZ_", Float.toString(SIZE_XZ),
                "_SIZE_Y_", Float.toString(SIZE_Y),
                "_VISIBILITY_EDGE_", Integer.toString(edgeFade),
                "_POSITIONAL_COLORING_", "1",
                "_DISTANT_HORIZONS_", "1",
                "_WORLD_CURVATURE_", "0"));
        shadingProgram = link("betterclouds_shading.vsh", "betterclouds_shading.fsh", Map.of(
                "_BLIT_DEPTH_", "1",
                "_UINT_COVERAGE_", "1",
                "_CELESTIAL_BODY_HALO_", "1"));
        GL20C.glUseProgram(coverageProgram);
        GL20C.glUniform1i(loc(coverageProgram, "u_depth_texture"), 0);
        GL20C.glUniform1i(loc(coverageProgram, "u_noise_texture"), 5);
        GL20C.glUniform1i(loc(coverageProgram, "u_dh_depth_texture"), 6);
        GL20C.glUseProgram(shadingProgram);
        GL20C.glUniform1i(loc(shadingProgram, "u_depth_texture"), 1);
        GL20C.glUniform1i(loc(shadingProgram, "u_data_texture"), 2);
        GL20C.glUniform1i(loc(shadingProgram, "u_coverage_texture"), 3);
        GL20C.glUniform1i(loc(shadingProgram, "u_light_texture"), 4);
        GL20C.glUseProgram(depthProgram);
        GL20C.glUniform1i(loc(depthProgram, "u_depth_texture"), 6);
        GL20C.glUseProgram(0);
    }

    private static int loc(int program, String name) {
        return UNIFORMS.computeIfAbsent(program + ":" + name, k -> GL20C.glGetUniformLocation(program, name));
    }

    private static void buildCube() {
        cubeVao = GL30C.glGenVertexArrays();
        GL30C.glBindVertexArray(cubeVao);
        cubeVbo = GL15C.glGenBuffers();
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, cubeVbo);
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, BcGenerator.CUBE_MESH, GL15C.GL_STATIC_DRAW);
        GL20C.glEnableVertexAttribArray(0);
        GL20C.glVertexAttribPointer(0, 3, GL11C.GL_FLOAT, false, 0, 0);
        GL30C.glBindVertexArray(0);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, 0);
    }

    private static void buildFramebuffer(int w, int h) {
        deleteFramebuffer();
        fboW = w;
        fboH = h;
        fbo = GL30C.glGenFramebuffers();
        GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, fbo);

        dataTex = GL11C.glGenTextures();
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, dataTex);
        GL42C.glTexStorage2D(GL11C.GL_TEXTURE_2D, 1, GL11C.GL_RGB8, w, h);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, dataTex, 0);
        GL20C.glDrawBuffers(new int[]{GL30C.GL_COLOR_ATTACHMENT0});

        //depth + stencil texture: the stencil counts the overlapping cloud layers, the depth is the nearest cloud
        coverageTex = GL11C.glGenTextures();
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, coverageTex);
        GL42C.glTexStorage2D(GL11C.GL_TEXTURE_2D, 1, GL30C.GL_DEPTH24_STENCIL8, w, h);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL43C.GL_DEPTH_STENCIL_TEXTURE_MODE, GL30C.GL_STENCIL_INDEX);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_DEPTH_STENCIL_ATTACHMENT, GL11C.GL_TEXTURE_2D, coverageTex, 0);

        coverageDepthView = GL11C.glGenTextures();
        GL43C.glTextureView(coverageDepthView, GL11C.GL_TEXTURE_2D, coverageTex, GL30C.GL_DEPTH24_STENCIL8, 0, 1, 0, 1);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, coverageDepthView);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL43C.GL_DEPTH_STENCIL_TEXTURE_MODE, GL11C.GL_DEPTH_COMPONENT);

        int status = GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER);
        if (status != GL30C.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Better Clouds framebuffer incomplete: " + status);
        }
    }

    // ------------------------------------------------------------------ drawing
    private static void draw(Minecraft mc, ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projection) {
        var target = mc.getMainRenderTarget();
        int mainDepth = target.getDepthTextureId();
        if (mainDepth == 0) return;

        boolean fancy = mc.options.getCloudsType() == CloudStatus.FANCY;
        var cfg = config(mc);
        //settings that need new geometry or a new buffer
        int edge = fadeEdge(cfg.blockDistance);
        if (generatorFancy != fancy || generatorDistance != cfg.blockDistance || generatorEdge != edge) {
            boolean distanceChanged = generatorDistance != cfg.blockDistance || generatorEdge != edge;
            rebuildGenerators(mc, fancy);
            if (distanceChanged) {
                //the fade edge is compiled into the coverage shader
                generatorDistance = cfg.blockDistance;
                generatorEdge = edge;
                int old = coverageProgram;
                try {
                    int e = edge;
                    int newProgram = link("betterclouds_coverage.vsh", "betterclouds_coverage.fsh", Map.of(
                            "_SIZE_XZ_", Float.toString(SIZE_XZ), "_SIZE_Y_", Float.toString(SIZE_Y), "_VISIBILITY_EDGE_", Integer.toString(e),
                            "_POSITIONAL_COLORING_", "1", "_DISTANT_HORIZONS_", "1", "_WORLD_CURVATURE_", "0"));
                    GL20C.glDeleteProgram(old);
                    UNIFORMS.keySet().removeIf(k -> k.startsWith(old + ":"));
                    coverageProgram = newProgram;
                    GL20C.glUseProgram(coverageProgram);
                    GL20C.glUniform1i(loc(coverageProgram, "u_depth_texture"), 0);
                    GL20C.glUniform1i(loc(coverageProgram, "u_noise_texture"), 5);
                    GL20C.glUniform1i(loc(coverageProgram, "u_dh_depth_texture"), 6);
                } catch (java.io.IOException ex) {
                    throw new IllegalStateException(ex);
                }
            }
        }

        float cloudsHeight = NoviuxClouds.cloudHeight(level);
        CAM.set(camX, camY, camZ);

        float raininess = Math.max(0.6f * level.getRainLevel(partialTick), level.getThunderLevel(partialTick));
        float cloudiness = raininess * 0.3f + 0.5f;

        var guard = GlStateGuard.capture();
        try {
            for (int ring = 0; ring < generators.length; ring++) {
                var generator = generators[ring];
                generator.bind();
                generator.update(CAM, ticks + partialTick, ringConfig(mc, ring), cloudiness);
                //swap before generating: a new task writes into the buffer that swap reads from
                if (generator.canSwap()) generator.swap();
                if (generator.canGenerate() && !generator.generating()) generator.generate();
                generator.unbind();
            }

            //matrices: same construction as Better Clouds, with an own projection (larger far plane)
            float near = 0.05f;//vanilla near plane
            //own near plane: the clouds fade in from 26 blocks, so nothing nearer is drawn; a far larger near plane keeps the 24 bit depth precise out to the LOD edge
            float ownNear = 4f;
            float vanillaFar = mc.gameRenderer.getDepthFar();
            float ownFar = Math.max(vanillaFar, cfg.blockDistance * 1.6f + 512f);
            buildOwnProjection(projection, near, ownNear, vanillaFar, ownFar);

            Matrix4f viewMat = new Matrix4f(poseStack.last().pose());
            TEMP.set(viewMat);
            ROT_PROJ.set(P);
            TEMP.m30(0);
            TEMP.m31(0);
            TEMP.m32(0);
            TEMP.m33(0);
            TEMP.m23(0);
            TEMP.m13(0);
            TEMP.m03(0);
            ROT_PROJ.mul(TEMP);

            if (fboW != target.width || fboH != target.height || fbo == 0) buildFramebuffer(target.width, target.height);

            boolean haveLod = NoviuxClouds.lodAvailable();
            Matrix4f dhP = new Matrix4f();
            if (haveLod) {
                //LOD projection = LOD view-projection without the view
                dhP.set(NoviuxClouds.lodMvp()).mul(new Matrix4f(viewMat).invert());
            }

            int drawFbo = guard.drawFramebuffer();

            // -------- coverage pass
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, fbo);
            GL11C.glViewport(0, 0, fboW, fboH);
            GL11C.glColorMask(true, true, true, true);
            GL11C.glClearColor(0, 0, 0, 0);
            GL11C.glClearDepth(1);
            GL11C.glDepthMask(true);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            GL11C.glEnable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthFunc(GL11C.GL_LESS);
            GL11C.glDisable(GL11C.GL_BLEND);
            GL11C.glEnable(GL11C.GL_STENCIL_TEST);
            GL11C.glStencilMask(0xff);
            GL11C.glClearStencil(0);
            GL11C.glStencilOp(GL11C.GL_KEEP, GL11C.GL_INCR, GL11C.GL_INCR);
            GL11C.glStencilFunc(GL11C.GL_ALWAYS, 0xff, 0xff);
            if (fancy) GL11C.glEnable(GL11C.GL_CULL_FACE); else GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glClear(GL11C.GL_STENCIL_BUFFER_BIT | GL11C.GL_COLOR_BUFFER_BIT | GL11C.GL_DEPTH_BUFFER_BIT);

            GL20C.glUseProgram(coverageProgram);
            P.get(M16);
            GL20C.glUniformMatrix4fv(loc(coverageProgram, "u_mc_p_matrix"), false, M16);
            dhP.get(M16);
            GL20C.glUniformMatrix4fv(loc(coverageProgram, "u_dh_p_matrix"), false, M16);
            GL20C.glUniform4f(loc(coverageProgram, "u_lod"), haveLod ? 1f : 0f, NoviuxClouds.lodZeroOne() ? 1f : 0f, NoviuxClouds.lodReverse() ? 1f : 0f, haveLod ? (float) NoviuxClouds.lodWidth() / target.width : 1f);
            GL20C.glUniform4f(loc(coverageProgram, "u_proj"), ownNear, ownFar, near, vanillaFar);
            GL20C.glUniform4f(loc(coverageProgram, "u_bounding_box"), (float) camX, (float) camZ, cfg.blockDistance - cfg.chunkSize / 2f, cfg.yRange + SIZE_Y);
            GL20C.glUniform1f(loc(coverageProgram, "u_time"), (ticks + partialTick) / 20f);
            GL20C.glUniform3f(loc(coverageProgram, "u_miscellaneous"), SCALE_FALLOFF_MIN, WIND_EFFECT, WIND_SPEED);
            GL20C.glUniform2f(loc(coverageProgram, "u_fog_range"), Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY);

            GL45C.glBindSampler(0, 0);
            GL45C.glBindSampler(5, 0);
            GL45C.glBindSampler(6, 0);
            GL45C.glBindTextureUnit(0, mainDepth);
            GL45C.glBindTextureUnit(5, noiseTexture(mc));
            GL45C.glBindTextureUnit(6, haveLod ? NoviuxClouds.lodDepthTex() : mainDepth);

            //frustum from P * rotation with a proper w: the zeroed m33 of ROT_PROJ (kept for the shading shader ray reconstruction) drops the z translation term of P,
            // which collapsed the near and far planes and made the chunk culling reject clouds unless the player looked almost straight up (clouds only rendered when looking at the sky)
            var frustumMat = new Matrix4f(P).mul(new Matrix4f(viewMat).m30(0).m31(0).m32(0));
            var frustum = new FrustumIntersection(frustumMat);
            for (int ring = 0; ring < generators.length; ring++) {
                var generator = generators[ring];
                if (!generator.canRender()) continue;
                float ringScale = 1 << ring;
                double roX = generator.renderOriginX(camX), roZ = generator.renderOriginZ(camZ);
                //the full view matrix including its translation: with view bobbing the vanilla world is drawn as R*(p-cam) + t (t = the bob offset in view space), the clouds used
                // R*(p-cam) only and so did not move with the world when the player walked (they seemed to bob against the terrain)
                MV.set(viewMat).translate((float) roX, (float) (cloudsHeight - camY), (float) roZ);
                MV.get(M16);
                GL20C.glUniformMatrix4fv(loc(coverageProgram, "u_mv_matrix"), false, M16);
                GL20C.glUniform3f(loc(coverageProgram, "u_origin_offset"), (float) -roX, (float) (camY - cloudsHeight), (float) -roZ);
                GL20C.glUniform1f(loc(coverageProgram, "u_size_scale"), ringScale);
                float padXZ = SIZE_XZ * ringScale, padY = SIZE_Y * ringScale;
                generator.bind();
                int runStart = -1, runCount = 0;
                int instanceVertexCount = generator.instanceVertexCount();
                var chunks = generator.chunks();
                for (var chunk : chunks) {
                    var b = chunk.bounds();
                    boolean visible = frustum.testAab(
                            (float) (b.minX + roX - padXZ), (float) (b.minY + (cloudsHeight - camY) - padY), (float) (b.minZ + roZ - padXZ),
                            (float) (b.maxX + roX + padXZ), (float) (b.maxY + (cloudsHeight - camY) + padY), (float) (b.maxZ + roZ + padXZ));
                    if (!visible) {
                        if (runCount != 0) {
                            GL42C.glDrawArraysInstancedBaseInstance(GL11C.GL_TRIANGLE_STRIP, 0, instanceVertexCount, runCount, runStart);
                        }
                        runStart = -1;
                        runCount = 0;
                    } else {
                        if (runStart == -1) runStart = chunk.start();
                        runCount += chunk.count();
                    }
                }
                if (runCount != 0) {
                    GL42C.glDrawArraysInstancedBaseInstance(GL11C.GL_TRIANGLE_STRIP, 0, instanceVertexCount, runCount, runStart);
                }
                generator.unbind();
            }

            // -------- shading pass into the framebuffer the clouds were requested for
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, drawFbo);
            GL11C.glViewport(0, 0, target.width, target.height);
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glEnable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthFunc(GL11C.GL_LESS);
            GL11C.glDepthMask(true);
            GL11C.glEnable(GL11C.GL_BLEND);
            GL14C.glBlendEquation(GL14C.GL_FUNC_ADD);
            GL14C.glBlendFuncSeparate(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE_MINUS_SRC_ALPHA, GL11C.GL_ONE, GL11C.GL_ONE_MINUS_SRC_ALPHA);
            GL11C.glColorMask(true, true, true, true);

            GL45C.glBindTextureUnit(1, coverageDepthView);
            GL45C.glBindTextureUnit(2, dataTex);
            GL45C.glBindTextureUnit(3, coverageTex);
            GL45C.glBindTextureUnit(4, lightTexture(mc));
            for (int u = 1; u <= 4; u++) GL45C.glBindSampler(u, 0);

            float effectLuma = effectLuminance(level, CAM, partialTick);
            long skyTime = level.getDayTime() % 24000;
            float skyAngleRad = level.getSunAngle(partialTick);
            float sunPathAngleRad = (float) Math.toRadians(SUN_PATH_ANGLE);
            float dayNightFactor = dayNightFactor(skyTime);
            float brightness = ((1 - dayNightFactor) * NIGHT_BRIGHTNESS + dayNightFactor * DAY_BRIGHTNESS) * VoxyConfig.CONFIG.betterCloudsBrightnessPercent / 100f;
            float sunAxisY = Mth.sin(sunPathAngleRad);
            float sunAxisZ = Mth.cos(sunPathAngleRad);
            Vector3f sunDir = TEMP_VEC.set(1, 0, 0).rotateAxis(skyAngleRad + Mth.HALF_PI, 0, sunAxisY, sunAxisZ);

            GL20C.glUseProgram(shadingProgram);
            ROT_PROJ.get(M16);
            GL20C.glUniformMatrix4fv(loc(shadingProgram, "u_vp_matrix"), false, M16);
            GL20C.glUniform4f(loc(shadingProgram, "u_proj"), ownNear, ownFar, near, vanillaFar);
            GL20C.glUniform4f(loc(shadingProgram, "u_sun_direction"), sunDir.x, sunDir.y, sunDir.z, (level.getDayTime() % 24000) / 24000f);
            GL20C.glUniform3f(loc(shadingProgram, "u_sun_axis"), 0, sunAxisY, sunAxisZ);
            GL20C.glUniform3f(loc(shadingProgram, "u_opacity"), 0.2f * VoxyConfig.CONFIG.betterCloudsOpacityPercent / 100f, OPACITY_FACTOR, OPACITY_EXPONENT);
            GL20C.glUniform4f(loc(shadingProgram, "u_color_grading"), brightness, 1f / GAMMA, effectLuma, SATURATION);
            GL20C.glUniform3f(loc(shadingProgram, "u_tint"), 1f, 1f, 1f);
            {//night floor: the vanilla cloud colour (already dimmed by night and rain) but never darker than a dim blue grey, scaled by the brightness setting
                Vec3 cc = level.getCloudColor(partialTick);
                float k = VoxyConfig.CONFIG.betterCloudsBrightnessPercent / 100f;
                GL20C.glUniform3f(loc(shadingProgram, "u_min_color"), (float) Math.max(cc.x, 0.20) * k, (float) Math.max(cc.y, 0.21) * k, (float) Math.max(cc.z, 0.28) * k);
            }
            GL20C.glUniform1f(loc(shadingProgram, "u_noise_factor"), COLOR_VARIATION);
            GL30C.glBindVertexArray(cubeVao);
            GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, BcGenerator.CUBE_MESH_VERTEX_COUNT);
            GL30C.glBindVertexArray(0);
        } finally {
            guard.restore();
        }
    }

    /**
     * P = the projection of this frame. In 1.20.1 it is clean perspective * B, B being the rigid view bobbing / hurt tilt / nausea transform the game multiplies into the
     * projection (the view matrix only holds the camera rotation). The own projection must keep B and only swap the depth range: P_own = perspective(ownFar) * B.
     * Overwriting m22/m32 of P directly (the old code) mixed the depth row with B's rotation, so the cloud depth no longer matched the terrain depth while walking (clouds
     * shimmered and clipped against terrain / LODs with every step). If the game keeps the bobbing in the view matrix instead, B is the identity and this is the same as before.
     */
    private static void buildOwnProjection(Matrix4f proj, float near, float ownNear, float vanillaFar, float ownFar) {
        float sx = (float) Math.sqrt(proj.m00() * proj.m00() + proj.m10() * proj.m10() + proj.m20() * proj.m20());
        float sy = (float) Math.sqrt(proj.m01() * proj.m01() + proj.m11() * proj.m11() + proj.m21() * proj.m21());
        boolean ok = sx > 1.0e-4f && sy > 1.0e-4f && Float.isFinite(sx) && Float.isFinite(sy);
        if (ok) {
            Matrix4f p0 = perspective(sx, sy, near, vanillaFar);
            Matrix4f bob = new Matrix4f(p0).invert().mul(proj);
            //B must be a rigid transform (last row 0 0 0 1); anything else means the projection is not what was assumed
            ok = Math.abs(bob.m03()) < 1.0e-3f && Math.abs(bob.m13()) < 1.0e-3f && Math.abs(bob.m23()) < 1.0e-3f && Math.abs(bob.m33() - 1f) < 1.0e-3f;
            if (ok) {
                P.set(perspective(sx, sy, ownNear, ownFar)).mul(bob);
                if (!loggedBob) {
                    loggedBob = true;
                    Logger.info("noviux better clouds: projection split, f/aspect=" + sx + " f=" + sy + ", bob translation " + bob.m30() + "," + bob.m31() + "," + bob.m32() + " (first frame)");
                }
                return;
            }
        }
        if (!loggedBob) {
            loggedBob = true;
            Logger.info("noviux better clouds: projection did not split into perspective * bobbing, using the plain depth override");
        }
        P.set(proj);
        P.m22((ownFar + ownNear) / (ownNear - ownFar));
        P.m32(2f * ownFar * ownNear / (ownNear - ownFar));
    }

    private static Matrix4f perspective(float sx, float sy, float near, float far) {
        Matrix4f m = new Matrix4f().zero();
        m.m00(sx).m11(sy).m22((far + near) / (near - far)).m32(2f * far * near / (near - far)).m23(-1f);
        return m;
    }

    private static int noiseTexture(Minecraft mc) {
        int id = mc.getTextureManager().getTexture(NOISE_TEXTURE).getId();
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_WRAP_S, GL11C.GL_REPEAT);
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_WRAP_T, GL11C.GL_REPEAT);
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
        return id;
    }

    private static int lightTexture(Minecraft mc) {
        int id = mc.getTextureManager().getTexture(LIGHTING_TEXTURE).getId();
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_WRAP_S, GL12ClampToEdge());
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_WRAP_T, GL11C.GL_REPEAT);
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
        GL45C.glTextureParameteri(id, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
        return id;
    }

    private static int GL12ClampToEdge() {
        return org.lwjgl.opengl.GL12C.GL_CLAMP_TO_EDGE;
    }

    private static float effectLuminance(ClientLevel level, Vector3d cam, float partialTick) {
        //Better Clouds also mixes in the fog colour; the sky colour stands in for it here (they are the same near the horizon)
        Vec3 skyColor = level.getSkyColor(new Vec3(cam.x, cam.y, cam.z), partialTick);
        Vec3 cloudsColor = level.getCloudColor(partialTick);
        double r = (cloudsColor.x * 2 + skyColor.x * 1.5786 + skyColor.x * 1.2458) / 4;
        double g = (cloudsColor.y * 2 + skyColor.y * 1.5786 + skyColor.y * 1.2458) / 4;
        double b = (cloudsColor.z * 2 + skyColor.z * 1.5786 + skyColor.z * 1.2458) / 4;
        double luma = r * 0.299 + g * 0.587 + b * 0.114;
        return (float) Math.min(Math.max(luma * 0.95 + 0.05, 0.0), 1.0);
    }

    private static float dayNightFactor(float time) {
        if (time <= 6000 || time > 18000) {
            if (time > 18000) time -= 24000;
            return smoothstep(time, SUNRISE_START, SUNRISE_END);
        } else {
            return 1 - smoothstep(time, SUNSET_START, SUNSET_END);
        }
    }

    private static float smoothstep(float x, float e0, float e1) {
        x = Mth.clamp((x - e0) / (e1 - e0), 0, 1);
        return x * x * (3 - 2 * x);
    }
}
