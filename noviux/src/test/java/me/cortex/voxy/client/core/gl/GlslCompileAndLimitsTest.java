package me.cortex.voxy.client.core.gl;

import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.ExtMeshShaderDispatch;
import me.cortex.voxy.forge.GlStateGuard;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless 1x1 GLFW OpenGL 4.6 Core shader-compilation, hardware-capability probe,
 * and binding-ceiling regression gate (runs in ./gradlew test without launching Minecraft).
 */
class GlslCompileAndLimitsTest {

    private static final int GL_SUBGROUP_SIZE_KHR = 0x9532;
    private static final int GL_SUBGROUP_SUPPORTED_FEATURES_KHR = 0x9534;
    private static final int GL_MAX_COMPUTE_SHARED_MEMORY_SIZE = 0x8262;
    private static final int NVIDIA_MAX_IMAGE_UNITS = 8;
    private static final int IRIS_MAX_UBO_BINDING = 4;     // 0..4 (Iris reserves 5+)
    private static final int IRIS_MAX_SSBO_BINDING = 5;    // 0..5 (Iris reserves 10+)
    private static final int IRIS_MAX_SAMPLER_BINDING = 5; // 0..5 (Iris reserves 6+)

    private static final Set<Integer> IMAGE_TYPES = Set.of(
            GL42C.GL_IMAGE_1D, GL42C.GL_IMAGE_2D, GL42C.GL_IMAGE_3D, GL42C.GL_IMAGE_2D_RECT,
            GL42C.GL_IMAGE_CUBE, GL42C.GL_IMAGE_BUFFER, GL42C.GL_IMAGE_1D_ARRAY, GL42C.GL_IMAGE_2D_ARRAY,
            GL42C.GL_IMAGE_CUBE_MAP_ARRAY, GL42C.GL_IMAGE_2D_MULTISAMPLE, GL42C.GL_IMAGE_2D_MULTISAMPLE_ARRAY,
            GL42C.GL_INT_IMAGE_1D, GL42C.GL_INT_IMAGE_2D, GL42C.GL_INT_IMAGE_3D, GL42C.GL_INT_IMAGE_2D_RECT,
            GL42C.GL_INT_IMAGE_CUBE, GL42C.GL_INT_IMAGE_BUFFER, GL42C.GL_INT_IMAGE_1D_ARRAY, GL42C.GL_INT_IMAGE_2D_ARRAY,
            GL42C.GL_INT_IMAGE_CUBE_MAP_ARRAY, GL42C.GL_INT_IMAGE_2D_MULTISAMPLE, GL42C.GL_INT_IMAGE_2D_MULTISAMPLE_ARRAY,
            GL42C.GL_UNSIGNED_INT_IMAGE_1D, GL42C.GL_UNSIGNED_INT_IMAGE_2D, GL42C.GL_UNSIGNED_INT_IMAGE_3D, GL42C.GL_UNSIGNED_INT_IMAGE_2D_RECT,
            GL42C.GL_UNSIGNED_INT_IMAGE_CUBE, GL42C.GL_UNSIGNED_INT_IMAGE_BUFFER, GL42C.GL_UNSIGNED_INT_IMAGE_1D_ARRAY, GL42C.GL_UNSIGNED_INT_IMAGE_2D_ARRAY,
            GL42C.GL_UNSIGNED_INT_IMAGE_CUBE_MAP_ARRAY, GL42C.GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE, GL42C.GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE_ARRAY
    );

    private static final Set<Integer> SAMPLER_TYPES = Set.of(
            GL20C.GL_SAMPLER_1D, GL20C.GL_SAMPLER_2D, GL20C.GL_SAMPLER_3D, GL20C.GL_SAMPLER_CUBE,
            GL20C.GL_SAMPLER_1D_SHADOW, GL20C.GL_SAMPLER_2D_SHADOW,
            GL30C.GL_SAMPLER_1D_ARRAY, GL30C.GL_SAMPLER_2D_ARRAY, GL30C.GL_SAMPLER_1D_ARRAY_SHADOW,
            GL30C.GL_SAMPLER_2D_ARRAY_SHADOW, GL30C.GL_SAMPLER_CUBE_SHADOW,
            GL30C.GL_INT_SAMPLER_1D, GL30C.GL_INT_SAMPLER_2D, GL30C.GL_INT_SAMPLER_3D, GL30C.GL_INT_SAMPLER_CUBE,
            GL30C.GL_INT_SAMPLER_1D_ARRAY, GL30C.GL_INT_SAMPLER_2D_ARRAY,
            GL30C.GL_UNSIGNED_INT_SAMPLER_1D, GL30C.GL_UNSIGNED_INT_SAMPLER_2D, GL30C.GL_UNSIGNED_INT_SAMPLER_3D, GL30C.GL_UNSIGNED_INT_SAMPLER_CUBE,
            GL30C.GL_UNSIGNED_INT_SAMPLER_1D_ARRAY, GL30C.GL_UNSIGNED_INT_SAMPLER_2D_ARRAY,
            GL31C.GL_SAMPLER_2D_RECT, GL31C.GL_SAMPLER_2D_RECT_SHADOW, GL31C.GL_SAMPLER_BUFFER,
            GL31C.GL_INT_SAMPLER_2D_RECT, GL31C.GL_INT_SAMPLER_BUFFER,
            GL31C.GL_UNSIGNED_INT_SAMPLER_2D_RECT, GL31C.GL_UNSIGNED_INT_SAMPLER_BUFFER,
            GL32C.GL_SAMPLER_2D_MULTISAMPLE, GL32C.GL_INT_SAMPLER_2D_MULTISAMPLE, GL32C.GL_UNSIGNED_INT_SAMPLER_2D_MULTISAMPLE,
            GL32C.GL_SAMPLER_2D_MULTISAMPLE_ARRAY, GL32C.GL_INT_SAMPLER_2D_MULTISAMPLE_ARRAY, GL32C.GL_UNSIGNED_INT_SAMPLER_2D_MULTISAMPLE_ARRAY
    );

    @Test
    void compileAllShadersAndEnforceHardwareAndIrisLimits() {
        Assumptions.assumeTrue(GLFW.glfwInit(), "GLFW failed to initialize (headless CI without display)");
        long window = 0L;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 6);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
            window = GLFW.glfwCreateWindow(1, 1, "noviux-glsl-check", 0L, 0L);
            Assumptions.assumeTrue(window != 0L, "Failed to create hidden GL 4.6 Core context");
            GLFW.glfwMakeContextCurrent(window);
            var cap = GL.createCapabilities();

            logGpuCapabilities(cap);

            // 1. Normal LOD terrain graphics program
            int terrainNormal = compileAndLinkGraphics(
                    "terrainNormal",
                    injectDefines(ShaderLoader.parse("voxy:lod/gl46/quads3.vert"), Map.of()),
                    injectDefines(ShaderLoader.parse("voxy:lod/gl46/quads.frag"), Map.of())
            );
            assertBindingLimits("terrainNormal", terrainNormal, true);
            GL20C.glDeleteProgram(terrainNormal);

            // 2. Patched LOD terrain graphics program (Iris/Neovis voxy_emitFragment contract)
            String patchedFragSrc = injectDefines(
                    ShaderLoader.parse("voxy:lod/gl46/quads.frag"),
                    Map.of("PATCHED_SHADER", "", "PATCHED_SHADER_ALLOW_DERIVATIVES", "")
            ) + "\nlayout(location = 0) out vec4 stubOut;\nvoid voxy_emitFragment(VoxyFragmentParameters p) { stubOut = p.sampledColour; }\n";
            int terrainPatched = compileAndLinkGraphics(
                    "terrainPatched",
                    injectDefines(ShaderLoader.parse("voxy:lod/gl46/quads3.vert"), Map.of()),
                    patchedFragSrc
            );
            assertBindingLimits("terrainPatched", terrainPatched, true);
            GL20C.glDeleteProgram(terrainPatched);

            // 3. cmdgen.comp
            checkCompute("cmdgen.comp", "voxy:lod/gl46/cmdgen.comp", Map.of(
                    "TRANSLUCENT_WRITE_BASE", "1024",
                    "TEMPORAL_OFFSET", "500000",
                    "TRANSLUCENT_DISTANCE_BUFFER_BINDING", "7"
            ));

            // 4. prep.comp
            checkCompute("prep.comp", "voxy:lod/gl46/prep.comp", Map.of());

            // 5. buildtranslucents.comp
            checkCompute("buildtranslucents.comp", "voxy:lod/gl46/buildtranslucents.comp", Map.of(
                    "TRANSLUCENT_WRITE_BASE", "1024",
                    "TRANSLUCENT_DISTANCE_BUFFER_BINDING", "5",
                    "TRANSLUCENT_OFFSET", "400000"
            ));

            // 6. cull/raster
            int cull = compileAndLinkGraphics(
                    "cull/raster",
                    ShaderLoader.parse("voxy:lod/gl46/cull/raster.vert"),
                    ShaderLoader.parse("voxy:lod/gl46/cull/raster.frag")
            );
            assertBindingLimits("cull/raster", cull, false);
            GL20C.glDeleteProgram(cull);

            // 7. Prefix sums (subgroup shader checked when GL_KHR_shader_subgroup is supported)
            if (cap.GL_KHR_shader_subgroup) {
                checkCompute("inital3.comp", "voxy:util/prefixsum/inital3.comp", Map.of("IO_BUFFER", "0"));
            }
            checkCompute("simple.comp", "voxy:util/prefixsum/simple.comp", Map.of("IO_BUFFER", "0"));

            // 8. Hierarchical traversal (strips printf debug calls just like PrintfDebugUtil.PRINTF_processor)
            checkCompute("traversal_dev.comp", "voxy:lod/hierarchical/traversal_dev.comp", Map.ofEntries(
                    Map.entry("MAX_ITERATIONS", "5"),
                    Map.entry("LOCAL_SIZE_BITS", "5"),
                    Map.entry("MAX_REQUEST_QUEUE_SIZE", "50"),
                    Map.entry("HIZ_BINDING", "0"),
                    Map.entry("SCENE_UNIFORM_BINDING", "1"),
                    Map.entry("REQUEST_QUEUE_BINDING", "2"),
                    Map.entry("RENDER_QUEUE_BINDING", "3"),
                    Map.entry("NODE_DATA_BINDING", "4"),
                    Map.entry("NODE_QUEUE_INDEX_BINDING", "5"),
                    Map.entry("NODE_QUEUE_META_BINDING", "6"),
                    Map.entry("NODE_QUEUE_SOURCE_BINDING", "7"),
                    Map.entry("NODE_QUEUE_SINK_BINDING", "8"),
                    Map.entry("RENDER_TRACKER_BINDING", "9")
            ), true);

            // 9. memcpy.comp
            checkCompute("memcpy.comp", "voxy:util/memcpy.comp", Map.of(
                    "INPUT_HEADER_BUFFER_BINDING", "0",
                    "INPUT_DATA_BUFFER_BINDING", "1",
                    "OUTPUT_BUFFER_BINDING", "2"
            ));

            // 10. lightmap_lut.comp
            checkCompute("lightmap_lut.comp", "voxy:util/lightmap_lut.comp", Map.of());

            // 11. post/ssao.comp
            checkCompute("ssao.comp", "voxy:post/ssao.comp", Map.of());

            // 12. Post fullscreen passes
            int setupStencil = compileAndLinkGraphics(
                    "setup_stencil_depth",
                    ShaderLoader.parse("voxy:post/fullscreen.vert"),
                    ShaderLoader.parse("voxy:post/setup_stencil_depth.frag")
            );
            assertBindingLimits("setup_stencil_depth", setupStencil, false);
            GL20C.glDeleteProgram(setupStencil);

            int blitCutout = compileAndLinkGraphics(
                    "blit_texture_depth_cutout",
                    ShaderLoader.parse("voxy:post/fullscreen.vert"),
                    injectDefines(
                            ShaderLoader.parse("voxy:post/blit_texture_depth_cutout.frag"),
                            Map.of("USE_ENV_FOG", "", "HAS_FADE", "", "EMIT_COLOUR", "")
                    )
            );
            assertBindingLimits("blit_texture_depth_cutout", blitCutout, false);
            GL20C.glDeleteProgram(blitCutout);

            // 13. Mesh Shader backend compute shaders
            checkCompute("mesh_prep.comp", "voxy:lod/mesh/mesh_prep.comp", Map.of());
            Map<String, String> meshCmdGenDefs = Map.ofEntries(
                    Map.entry("FAR_OPAQUE_BASE", "0"),
                    Map.entry("FAR_OPAQUE_CAP", "262144"),
                    Map.entry("NEAR_OPAQUE_BASE", "262144"),
                    Map.entry("NEAR_OPAQUE_CAP", "131072"),
                    Map.entry("TEMPORAL_FAR_BASE", "393216"),
                    Map.entry("TEMPORAL_FAR_CAP", "131072"),
                    Map.entry("TEMPORAL_NEAR_BASE", "524288"),
                    Map.entry("TEMPORAL_NEAR_CAP", "65536"),
                    Map.entry("TRANSLUCENT_WRITE_BASE", "1024"),
                    Map.entry("TRANSLUCENT_CAP", "98304"),
                    Map.entry("TRANSLUCENT_DISTANCE_BUFFER_BINDING", "6")
            );
            checkCompute("mesh_cmdgen.comp (no-subgroup)", "voxy:lod/mesh/mesh_cmdgen.comp", meshCmdGenDefs);
            if (cap.GL_KHR_shader_subgroup) {
                Map<String, String> sgDefs = new HashMap<>(meshCmdGenDefs);
                sgDefs.put("HAS_SUBGROUP", "");
                checkCompute("mesh_cmdgen.comp (subgroup)", "voxy:lod/mesh/mesh_cmdgen.comp", sgDefs);
            }
            checkCompute("mesh_finalize.comp (NV)", "voxy:lod/mesh/mesh_finalize.comp", Map.of(
                    "MAX_TASK_CHUNK", "65535",
                    "FAR_OPAQUE_CAP", "262144",
                    "NEAR_OPAQUE_CAP", "131072",
                    "TEMPORAL_FAR_CAP", "131072",
                    "TEMPORAL_NEAR_CAP", "65536",
                    "TRANSLUCENT_CAP", "98304"
            ));
            checkCompute("mesh_buildtranslucents.comp", "voxy:lod/mesh/mesh_buildtranslucents.comp", Map.of(
                    "TRANSLUCENT_WRITE_BASE", "1024",
                    "TRANSLUCENT_DISTANCE_BUFFER_BINDING", "5",
                    "TRANSLUCENT_BASE", "589824",
                    "TRANSLUCENT_CAP", "98304"
            ));

            // 14. Mesh Shader graphics variants (verified live when GL_NV_mesh_shader is present)
            assertEquals(cap.GL_NV_mesh_shader, ExtMeshShaderDispatch.isNvMeshShaderAvailable(),
                    "ExtMeshShaderDispatch NV availability mismatch");
            assertEquals(GL11C.glGetError(), GL11C.GL_NO_ERROR, "ExtMeshShaderDispatch probe raised GL error");
            if (ExtMeshShaderDispatch.isNvMeshShaderAvailable()) {
                checkMeshVariant("mesh Far Normal 32q", 32, false, false, false);
                checkMeshVariant("mesh Near Normal 32q", 32, true, false, false);
                checkMeshVariant("mesh Far Normal 16q", 16, false, false, false);
                checkMeshVariant("mesh Near Patched 32q+TAA", 32, true, true, true);
                checkMeshVariant("mesh Far Patched 32q", 32, false, true, false);
            }
        } finally {
            if (window != 0L) {
                GLFW.glfwDestroyWindow(window);
            }
            GLFW.glfwTerminate();
        }
    }

    @Test
    void glStateGuardCaptureRestoreHasZeroGlErrors() {
        Assumptions.assumeTrue(GLFW.glfwInit(), "GLFW failed to initialize (headless CI without display)");
        long window = 0L;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 6);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
            window = GLFW.glfwCreateWindow(1, 1, "noviux-state-guard-check", 0L, 0L);
            Assumptions.assumeTrue(window != 0L, "Failed to create hidden GL 4.6 Core context");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();

            while (GL11C.glGetError() != GL11C.GL_NO_ERROR) {}

            // Clear/restore across all 4 capture profiles + nested capture pooling
            GlStateGuard outer = GlStateGuard.captureForLod(true);
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "captureForLod(true) raised GL error");
            GlStateGuard inner = GlStateGuard.captureForLod(false);
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "captureForLod(false) raised GL error");
            inner.restore();
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "restore(captureForLod(false)) raised GL error");
            outer.restore();
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "restore(captureForLod(true)) raised GL error");

            GlStateGuard light = GlStateGuard.captureLight();
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "captureLight() raised GL error");
            light.restore();
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "restore(captureLight()) raised GL error");

            GlStateGuard def = GlStateGuard.capture();
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "capture() raised GL error");
            def.restore();
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "restore(capture()) raised GL error");
        } finally {
            if (window != 0L) {
                GLFW.glfwDestroyWindow(window);
            }
            GLFW.glfwTerminate();
        }
    }

    private static void logGpuCapabilities(GLCapabilities cap) {
        Set<String> exts = new HashSet<>();
        int extCount = GL11C.glGetInteger(GL30C.GL_NUM_EXTENSIONS);
        for (int i = 0; i < extCount; i++) {
            exts.add(GL30C.glGetStringi(GL11C.GL_EXTENSIONS, i));
        }
        int subgroupSize = cap.GL_KHR_shader_subgroup ? GL11C.glGetInteger(GL_SUBGROUP_SIZE_KHR) : -1;
        System.out.println("=== Noviux GPU Probe ===");
        System.out.println("Vendor: " + GL11C.glGetString(GL11C.GL_VENDOR));
        System.out.println("Renderer: " + GL11C.glGetString(GL11C.GL_RENDERER));
        System.out.println("Version: " + GL11C.glGetString(GL11C.GL_VERSION));
        System.out.println("Limits: subgroupSize=" + subgroupSize
                + " maxImageUnits=" + GL11C.glGetInteger(GL42C.GL_MAX_IMAGE_UNITS)
                + " maxFragSSBO=" + GL11C.glGetInteger(GL43C.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS)
                + " maxFragUBO=" + GL11C.glGetInteger(GL31C.GL_MAX_FRAGMENT_UNIFORM_BLOCKS)
                + " maxComputeShared=" + GL11C.glGetInteger(GL_MAX_COMPUTE_SHARED_MEMORY_SIZE)
                + " maxSSBOSize=" + GL32C.glGetInteger64(GL43C.GL_MAX_SHADER_STORAGE_BLOCK_SIZE));
        int subgroupFeatures = cap.GL_KHR_shader_subgroup ? GL11C.glGetInteger(GL_SUBGROUP_SUPPORTED_FEATURES_KHR) : 0;
        System.out.println("Extensions:"
                + " NV_mesh_shader=" + (cap.GL_NV_mesh_shader && exts.contains("GL_NV_mesh_shader"))
                + " EXT_mesh_shader=" + exts.contains("GL_EXT_mesh_shader")
                + " NV_frag_barycentric=" + (cap.GL_NV_fragment_shader_barycentric && exts.contains("GL_NV_fragment_shader_barycentric"))
                + " EXT_frag_barycentric=" + exts.contains("GL_EXT_fragment_shader_barycentric")
                + " ARB_texture_filter_minmax=" + (cap.GL_ARB_texture_filter_minmax && exts.contains("GL_ARB_texture_filter_minmax"))
                + " EXT_texture_filter_minmax=" + (cap.GL_EXT_texture_filter_minmax && exts.contains("GL_EXT_texture_filter_minmax"))
                + " NV_shader_atomic_int64=" + (cap.GL_NV_shader_atomic_int64 && exts.contains("GL_NV_shader_atomic_int64"))
                + " EXT_shader_atomic_int64=" + exts.contains("GL_EXT_shader_atomic_int64")
                + " NV_representative_fragment_test=" + (cap.GL_NV_representative_fragment_test && exts.contains("GL_NV_representative_fragment_test"))
                + " KHR_shader_subgroup=" + (cap.GL_KHR_shader_subgroup && exts.contains("GL_KHR_shader_subgroup"))
                + " subgroupFeatures=0x" + Integer.toHexString(subgroupFeatures));
        if (cap.GL_NV_mesh_shader) {
            System.out.println("NV_mesh_shader limits: maxTasks=" + GL11C.glGetInteger(NVMeshShader.GL_MAX_DRAW_MESH_TASKS_COUNT_NV)
                    + " maxMeshVerts=" + GL11C.glGetInteger(NVMeshShader.GL_MAX_MESH_OUTPUT_VERTICES_NV)
                    + " maxMeshPrims=" + GL11C.glGetInteger(NVMeshShader.GL_MAX_MESH_OUTPUT_PRIMITIVES_NV)
                    + " maxMeshTotalMem=" + GL11C.glGetInteger(NVMeshShader.GL_MAX_MESH_TOTAL_MEMORY_SIZE_NV)
                    + " maxTaskOut=" + GL11C.glGetInteger(NVMeshShader.GL_MAX_TASK_OUTPUT_COUNT_NV)
                    + " probe=" + ExtMeshShaderDispatch.summary());
        }
        System.out.println("========================");
    }

    private static void checkMeshVariant(
            String name,
            int quads,
            boolean checkDepthBound,
            boolean patched,
            boolean taaPatch
    ) {
        Map<String, String> common = new HashMap<>();
        common.put("MESHLET_QUADS", Integer.toString(quads));
        common.put("MESHLET_VERTICES", Integer.toString(quads * 4));
        common.put("MESHLET_PRIMITIVES", Integer.toString(quads * 2));
        common.put("MAX_TASK_CHUNK", "65535");
        if (checkDepthBound) {
            common.put("CHECK_DEPTH_BOUND", "");
        }
        if (patched) {
            common.put("PATCHED_SHADER", "");
            common.put("PATCHED_SHADER_ALLOW_DERIVATIVES", "");
        }
        if (taaPatch) {
            common.put("TAA_PATCH", "");
        }

        String taskSrc = injectDefines(ShaderLoader.parse("voxy:lod/mesh/meshlet.task"), common);
        String meshSrc = injectDefines(ShaderLoader.parse("voxy:lod/mesh/meshlet.mesh"), common);
        if (taaPatch) {
            meshSrc += "\nvec2 taaShift() { return vec2(0.001, -0.001); }\n";
        }
        String fragSrc = injectDefines(ShaderLoader.parse("voxy:lod/mesh/meshlet.frag"), common);
        if (patched) {
            fragSrc += "\nlayout(location = 0) out vec4 stubOut;\nvoid voxy_emitFragment(VoxyFragmentParameters p) { stubOut = p.sampledColour; }\n";
        }

        int ts = compileStage(name + " (task)", ShaderType.TASK.gl, taskSrc);
        int ms = compileStage(name + " (mesh)", ShaderType.MESH.gl, meshSrc);
        int fs = compileStage(name + " (frag)", GL20C.GL_FRAGMENT_SHADER, fragSrc);
        int prog = GL20C.glCreateProgram();
        GL20C.glAttachShader(prog, ts);
        GL20C.glAttachShader(prog, ms);
        GL20C.glAttachShader(prog, fs);
        GL20C.glLinkProgram(prog);
        GL20C.glDetachShader(prog, ts);
        GL20C.glDetachShader(prog, ms);
        GL20C.glDetachShader(prog, fs);
        GL20C.glDeleteShader(ts);
        GL20C.glDeleteShader(ms);
        GL20C.glDeleteShader(fs);
        String log = GL20C.glGetProgramInfoLog(prog);
        if (GL20C.glGetProgrami(prog, GL20C.GL_LINK_STATUS) != GL11C.GL_TRUE) {
            GL20C.glDeleteProgram(prog);
            fail(name + " link failed:\n" + log);
        }
        assertBindingLimits(name, prog, true);
        GL20C.glDeleteProgram(prog);
    }

    private static void checkCompute(String name, String resourceId, Map<String, String> defines) {
        checkCompute(name, resourceId, defines, false);
    }

    private static void checkCompute(String name, String resourceId, Map<String, String> defines, boolean stripPrintf) {
        String src = injectDefines(ShaderLoader.parse(resourceId), defines);
        if (stripPrintf) {
            src = src.replace("printf", "//printf");
        }
        int prog = compileAndLinkCompute(name, src);
        assertBindingLimits(name, prog, false);
        GL20C.glDeleteProgram(prog);
    }

    private static String injectDefines(String source, Map<String, String> defines) {
        if (defines.isEmpty()) return source;
        StringBuilder sb = new StringBuilder();
        for (var e : defines.entrySet()) {
            sb.append("#define ").append(e.getKey());
            if (!e.getValue().isEmpty()) {
                sb.append(' ').append(e.getValue());
            }
            sb.append('\n');
        }
        int nl = source.indexOf('\n');
        return source.substring(0, nl + 1) + sb + source.substring(nl + 1);
    }

    private static int compileStage(String label, int type, String src) {
        int shader = GL20C.glCreateShader(type);
        GL20C.glShaderSource(shader, src);
        GL20C.glCompileShader(shader);
        String log = GL20C.glGetShaderInfoLog(shader);
        int ok = GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS);
        if (ok != GL11C.GL_TRUE) {
            GL20C.glDeleteShader(shader);
            fail(label + " compile failed:\n" + log);
        }
        return shader;
    }

    private static int compileAndLinkGraphics(String name, String vertSrc, String fragSrc) {
        int vs = compileStage(name + " (vert)", GL20C.GL_VERTEX_SHADER, vertSrc);
        int fs = compileStage(name + " (frag)", GL20C.GL_FRAGMENT_SHADER, fragSrc);
        int prog = GL20C.glCreateProgram();
        GL20C.glAttachShader(prog, vs);
        GL20C.glAttachShader(prog, fs);
        GL20C.glLinkProgram(prog);
        GL20C.glDetachShader(prog, vs);
        GL20C.glDetachShader(prog, fs);
        GL20C.glDeleteShader(vs);
        GL20C.glDeleteShader(fs);
        String log = GL20C.glGetProgramInfoLog(prog);
        if (GL20C.glGetProgrami(prog, GL20C.GL_LINK_STATUS) != GL11C.GL_TRUE) {
            GL20C.glDeleteProgram(prog);
            fail(name + " link failed:\n" + log);
        }
        return prog;
    }

    private static int compileAndLinkCompute(String name, String compSrc) {
        int cs = compileStage(name + " (comp)", GL43C.GL_COMPUTE_SHADER, compSrc);
        int prog = GL20C.glCreateProgram();
        GL20C.glAttachShader(prog, cs);
        GL20C.glLinkProgram(prog);
        GL20C.glDetachShader(prog, cs);
        GL20C.glDeleteShader(cs);
        String log = GL20C.glGetProgramInfoLog(prog);
        if (GL20C.glGetProgrami(prog, GL20C.GL_LINK_STATUS) != GL11C.GL_TRUE) {
            GL20C.glDeleteProgram(prog);
            fail(name + " link failed:\n" + log);
        }
        return prog;
    }

    private static void assertBindingLimits(String name, int program, boolean enforceIrisCeiling) {
        int imageCount = 0;
        int activeUniforms = GL20C.glGetProgrami(program, GL20C.GL_ACTIVE_UNIFORMS);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer sizeBuf = stack.mallocInt(1);
            IntBuffer typeBuf = stack.mallocInt(1);
            for (int i = 0; i < activeUniforms; i++) {
                String uName = GL20C.glGetActiveUniform(program, i, sizeBuf, typeBuf);
                int type = typeBuf.get(0);
                if (IMAGE_TYPES.contains(type)) {
                    imageCount += sizeBuf.get(0);
                } else if (enforceIrisCeiling && SAMPLER_TYPES.contains(type)) {
                    int loc = GL20C.glGetUniformLocation(program, uName);
                    if (loc >= 0) {
                        int binding = GL20C.glGetUniformi(program, loc);
                        assertTrue(binding <= IRIS_MAX_SAMPLER_BINDING,
                                name + " sampler '" + uName + "' exceeds Iris limit (binding=" + binding + " > " + IRIS_MAX_SAMPLER_BINDING + ")");
                    }
                }
            }
        }
        assertTrue(imageCount <= NVIDIA_MAX_IMAGE_UNITS,
                name + " uses " + imageCount + " active image units (> NVIDIA cap " + NVIDIA_MAX_IMAGE_UNITS + ")");

        if (enforceIrisCeiling) {
            assertInterfaceBindingsBelow(name, program, GL43C.GL_UNIFORM_BLOCK, "UBO", IRIS_MAX_UBO_BINDING);
            assertInterfaceBindingsBelow(name, program, GL43C.GL_SHADER_STORAGE_BLOCK, "SSBO", IRIS_MAX_SSBO_BINDING);
        }
    }

    private static void assertInterfaceBindingsBelow(String progName, int program, int iface, String label, int maxAllowed) {
        int count = GL43C.glGetProgramInterfacei(program, iface, GL43C.GL_ACTIVE_RESOURCES);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer props = stack.ints(GL43C.GL_BUFFER_BINDING);
            IntBuffer result = stack.mallocInt(1);
            IntBuffer len = stack.mallocInt(1);
            for (int i = 0; i < count; i++) {
                String blockName = GL43C.glGetProgramResourceName(program, iface, i);
                GL43C.glGetProgramResourceiv(program, iface, i, props, len, result);
                int binding = result.get(0);
                assertTrue(binding <= maxAllowed,
                        progName + " " + label + " '" + blockName + "' exceeds Iris ceiling (binding=" + binding + " > " + maxAllowed + ")");
            }
        }
    }
}
