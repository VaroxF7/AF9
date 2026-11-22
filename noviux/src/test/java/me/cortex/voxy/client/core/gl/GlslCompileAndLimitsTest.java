package me.cortex.voxy.client.core.gl;

import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.ExtMeshShaderDispatch;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshViewport;
import me.cortex.voxy.forge.GlStateGuard;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless 1x1 GLFW OpenGL 4.6 Core shader-compilation, hardware-capability probe,
 * and binding-ceiling regression gate across ALL Track A + Track B + upgraded shaders
 * (runs in ./gradlew test without launching Minecraft).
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

            // 1. Legacy/Track B terrain graphics variants (Normal, Reverse-Z, Far-Solid Early-Z, SuperBatch, VisBuffer, Patched)
            checkGraphics("terrainNormal", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of(), true);
            checkGraphics("terrainNormal (ReverseZ)", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of("USE_REVERSE_Z", ""), true);
            checkGraphics("terrain Far-Solid EarlyZ", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of("FAR_SOLID_EARLYZ", ""), true);
            checkGraphics("terrain SuperBatch Near", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of("SUPERBATCH", ""), true);
            checkGraphics("terrain SuperBatch Far", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of("SUPERBATCH", "", "NO_BOUND_TEST", ""), true);
            checkGraphics("terrain VisBuffer", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of("VISBUFFER", ""), true);
            checkGraphics("terrain VisBuffer (ReverseZ)", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag", Map.of("VISBUFFER", "", "USE_REVERSE_Z", ""), true);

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

            // 2. Track B SuperBatch & Phase 3 VisBuffer + 64-bit SW Micro-Quad Rasterizer shaders
            checkCompute("superbatch/compact.comp", "voxy:lod/superbatch/compact.comp", Map.of(
                    "MAX_RUNS", "131072", "FALLBACK_CAP", "400000", "OPAQUE_MAX", "400000",
                    "TEMPORAL_MAX", "100000", "TEMPORAL_OFFSET", "500000"
            ));
            checkCompute("superbatch/expand.comp", "voxy:lod/superbatch/expand.comp", Map.of("MAX_RUNS", "131072"));
            checkCompute("superbatch/cmds.comp", "voxy:lod/superbatch/cmds.comp", Map.of(
                    "CHUNK_QUADS", "16380", "MAX_CHUNKS", "129", "FALLBACK_CAP", "400000"
            ));
            checkCompute("visbuf/resolve.comp (StandardZ)", "voxy:lod/visbuf/resolve.comp", Map.of());
            checkCompute("visbuf/resolve.comp (ReverseZ)", "voxy:lod/visbuf/resolve.comp", Map.of("USE_REVERSE_Z", ""));
            checkCompute("visbuf/swclassify.comp", "voxy:lod/visbuf/swclassify.comp", Map.of());
            checkCompute("visbuf/swfinalize.comp", "voxy:lod/visbuf/swfinalize.comp", Map.of());
            checkGraphics("visbuf/swmerge (StandardZ)", "voxy:post/fullscreen2.vert", "voxy:lod/visbuf/swmerge.frag", Map.of(), false);
            checkGraphics("visbuf/swmerge (ReverseZ)", "voxy:post/fullscreen2.vert", "voxy:lod/visbuf/swmerge.frag", Map.of("USE_REVERSE_Z", ""), false);
            checkGraphics("visbuf SuperBatch Overflow", "voxy:lod/gl46/quads3.vert", "voxy:lod/gl46/quads.frag",
                    Map.of("VISBUFFER", "", "SUPERBATCH", "", "NO_BOUND_TEST", ""), true);
            if (cap.GL_NV_shader_atomic_int64) {
                checkCompute("visbuf/swrast.comp (StandardZ + atomic_int64)", "voxy:lod/visbuf/swrast.comp", Map.of());
                checkCompute("visbuf/swrast.comp (ReverseZ + atomic_int64)", "voxy:lod/visbuf/swrast.comp", Map.of("USE_REVERSE_Z", ""));
            }

            // 3. Upgraded AMD MeshAmdBackend compute shaders (+ EXT mesh shaders when supported)
            checkCompute("meshamd/worklist.comp (no-sg)", "voxy:lod/meshamd/worklist.comp", Map.of("QUADS_PER_ITEM", "32"));
            if (cap.GL_KHR_shader_subgroup) {
                checkCompute("meshamd/worklist.comp (subgroup)", "voxy:lod/meshamd/worklist.comp", Map.of("QUADS_PER_ITEM", "32", "HAS_SUBGROUP", ""));
            }
            checkCompute("meshamd/dispatch.comp", "voxy:lod/meshamd/dispatch.comp", Map.of());
            if (ExtMeshShaderDispatch.isExtMeshShaderAvailable()) {
                checkAmdExtMeshVariant("meshamd quads128 Near", "voxy:lod/meshamd/quads128.mesh", Map.of("MESH_AMD", "", "SUBPIXEL_CULL", ""));
                checkAmdExtMeshVariant("meshamd quads128 Far-Solid EarlyZ", "voxy:lod/meshamd/quads128.mesh", Map.of("MESH_AMD", "", "SUBPIXEL_CULL", "", "NO_BOUND_TEST", "", "FAR_SOLID_EARLYZ", ""));
                checkAmdExtMeshVariant("meshamd quads128 ReverseZ", "voxy:lod/meshamd/quads128.mesh", Map.of("MESH_AMD", "", "SUBPIXEL_CULL", "", "USE_REVERSE_Z", ""));
                checkAmdExtMeshVariant("meshamd quads64 Near", "voxy:lod/meshamd/quads.mesh", Map.of("MESH_AMD", "", "SUBPIXEL_CULL", ""));
                checkAmdExtMeshVariant("meshamd quads64 Far-Solid EarlyZ", "voxy:lod/meshamd/quads.mesh", Map.of("MESH_AMD", "", "SUBPIXEL_CULL", "", "NO_BOUND_TEST", "", "FAR_SOLID_EARLYZ", ""));
            } else if (ExtMeshShaderDispatch.isNvMeshShaderAvailable()) {
                // Cross-validate AMD EXT mesh shader bodies on NVIDIA GL_NV_mesh_shader compiler
                checkAmdMeshSyntaxViaNvShim("meshamd quads128 (NV-shim)", "voxy:lod/meshamd/quads128.mesh", Map.of("SUBPIXEL_CULL", ""));
                checkAmdMeshSyntaxViaNvShim("meshamd quads128 ReverseZ (NV-shim)", "voxy:lod/meshamd/quads128.mesh", Map.of("SUBPIXEL_CULL", "", "USE_REVERSE_Z", ""));
                checkAmdMeshSyntaxViaNvShim("meshamd quads128 no-subpx (NV-shim)", "voxy:lod/meshamd/quads128.mesh", Map.of());
                checkAmdMeshSyntaxViaNvShim("meshamd quads64 (NV-shim)", "voxy:lod/meshamd/quads.mesh", Map.of("SUBPIXEL_CULL", ""));
                checkAmdMeshSyntaxViaNvShim("meshamd quads64 ReverseZ (NV-shim)", "voxy:lod/meshamd/quads.mesh", Map.of("SUBPIXEL_CULL", "", "USE_REVERSE_Z", ""));
            }

            // 4. Core MDIC compute & cull
            checkCompute("cmdgen.comp", "voxy:lod/gl46/cmdgen.comp", Map.of(
                    "TRANSLUCENT_WRITE_BASE", "1024", "TEMPORAL_OFFSET", "500000", "TRANSLUCENT_DISTANCE_BUFFER_BINDING", "7"
            ));
            checkCompute("prep.comp", "voxy:lod/gl46/prep.comp", Map.of());
            checkCompute("buildtranslucents.comp", "voxy:lod/gl46/buildtranslucents.comp", Map.of(
                    "TRANSLUCENT_WRITE_BASE", "1024", "TRANSLUCENT_DISTANCE_BUFFER_BINDING", "5", "TRANSLUCENT_OFFSET", "400000"
            ));
            checkGraphics("cull/raster", "voxy:lod/gl46/cull/raster.vert", "voxy:lod/gl46/cull/raster.frag", Map.of(), false);

            // 5. Prefix sums, Compute Hi-Z (B7: enforces <= 8 image units on NVIDIA), Traversal (B6 Wave64 + Reverse-Z)
            if (cap.GL_KHR_shader_subgroup) {
                checkCompute("inital3.comp", "voxy:util/prefixsum/inital3.comp", Map.of("IO_BUFFER", "0"));
            }
            checkCompute("simple.comp", "voxy:util/prefixsum/simple.comp", Map.of("IO_BUFFER", "0"));
            checkCompute("hiz.comp (StandardZ)", "voxy:hiz/hiz.comp", Map.of());
            checkCompute("hiz.comp (ReverseZ)", "voxy:hiz/hiz.comp", Map.of("USE_REVERSE_Z", ""));

            Map<String, String> travBase = Map.ofEntries(
                    Map.entry("MAX_ITERATIONS", "5"),
                    Map.entry("LOCAL_SIZE_BITS", "6"),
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
            );
            checkCompute("traversal_dev.comp (no-agg)", "voxy:lod/hierarchical/traversal_dev.comp", travBase, true);
            if (cap.GL_KHR_shader_subgroup) {
                Map<String, String> travAgg = new HashMap<>(travBase);
                travAgg.put("SUBGROUP_AGGREGATE", "");
                checkCompute("traversal_dev.comp (subgroup-agg)", "voxy:lod/hierarchical/traversal_dev.comp", travAgg, true);
                travAgg.put("USE_HIZ_MINMAX", "");
                checkCompute("traversal_dev.comp (subgroup-agg + hizMinmax)", "voxy:lod/hierarchical/traversal_dev.comp", travAgg, true);
                travAgg.put("USE_REVERSE_Z", "");
                checkCompute("traversal_dev.comp (subgroup-agg + hizMinmax + ReverseZ)", "voxy:lod/hierarchical/traversal_dev.comp", travAgg, true);
            }

            // 6. Utility & Post passes (Standard-Z + Reverse-Z + Meshlet AABB memcpy)
            checkCompute("memcpy.comp (with meshlet AABBs)", "voxy:util/memcpy.comp", Map.of(
                    "INPUT_HEADER_BUFFER_BINDING", "0", "INPUT_DATA_BUFFER_BINDING", "1",
                    "OUTPUT_BUFFER_BINDING", "2", "MESHLET_AABB_BUFFER_BINDING", "3"
            ));
            checkCompute("lightmap_lut.comp", "voxy:util/lightmap_lut.comp", Map.of());
            checkCompute("ssao.comp (StandardZ)", "voxy:post/ssao.comp", Map.of());
            checkCompute("ssao.comp (ReverseZ)", "voxy:post/ssao.comp", Map.of("USE_REVERSE_Z", ""));
            checkGraphics("setup_stencil_depth (StandardZ)", "voxy:post/fullscreen2.vert", "voxy:post/setup_stencil_depth.frag", Map.of(), false);
            checkGraphics("setup_stencil_depth (ReverseZ)", "voxy:post/fullscreen2.vert", "voxy:post/setup_stencil_depth.frag", Map.of("USE_REVERSE_Z", ""), false);
            checkGraphics("write_far_depth (ReverseZ)", "voxy:post/fullscreen2.vert", "voxy:post/write_far_depth.frag", Map.of("USE_REVERSE_Z", ""), false);
            checkGraphics("blit_texture_depth_cutout (StandardZ)", "voxy:post/fullscreen.vert", "voxy:post/blit_texture_depth_cutout.frag",
                    Map.of("USE_ENV_FOG", "", "HAS_FADE", "", "EMIT_COLOUR", ""), false);
            checkGraphics("blit_texture_depth_cutout (ReverseZ)", "voxy:post/fullscreen.vert", "voxy:post/blit_texture_depth_cutout.frag",
                    Map.of("USE_ENV_FOG", "", "HAS_FADE", "", "EMIT_COLOUR", "", "USE_REVERSE_Z", ""), false);

            // 7. Upgraded MeshShaderBackend compute shaders (7 regions + 32-run Warp32 task batching + Far-Solid Early-Z)
            checkCompute("mesh_prep.comp", "voxy:lod/mesh/mesh_prep.comp", Map.of());
            Map<String, String> meshCmdGenDefs = Map.ofEntries(
                    Map.entry("FAR_SOLID_BASE", Integer.toString(MeshViewport.FAR_SOLID_BASE)),
                    Map.entry("FAR_SOLID_CAP", Integer.toString(MeshViewport.FAR_SOLID_CAP)),
                    Map.entry("FAR_CUTOUT_BASE", Integer.toString(MeshViewport.FAR_CUTOUT_BASE)),
                    Map.entry("FAR_CUTOUT_CAP", Integer.toString(MeshViewport.FAR_CUTOUT_CAP)),
                    Map.entry("NEAR_OPAQUE_BASE", Integer.toString(MeshViewport.NEAR_OPAQUE_BASE)),
                    Map.entry("NEAR_OPAQUE_CAP", Integer.toString(MeshViewport.NEAR_OPAQUE_CAP)),
                    Map.entry("TEMPORAL_FAR_SOLID_BASE", Integer.toString(MeshViewport.TEMPORAL_FAR_SOLID_BASE)),
                    Map.entry("TEMPORAL_FAR_SOLID_CAP", Integer.toString(MeshViewport.TEMPORAL_FAR_SOLID_CAP)),
                    Map.entry("TEMPORAL_FAR_CUTOUT_BASE", Integer.toString(MeshViewport.TEMPORAL_FAR_CUTOUT_BASE)),
                    Map.entry("TEMPORAL_FAR_CUTOUT_CAP", Integer.toString(MeshViewport.TEMPORAL_FAR_CUTOUT_CAP)),
                    Map.entry("TEMPORAL_NEAR_BASE", Integer.toString(MeshViewport.TEMPORAL_NEAR_BASE)),
                    Map.entry("TEMPORAL_NEAR_CAP", Integer.toString(MeshViewport.TEMPORAL_NEAR_CAP)),
                    Map.entry("TRANSLUCENT_WRITE_BASE", "1024"),
                    Map.entry("TRANSLUCENT_CAP", Integer.toString(MeshViewport.TRANSLUCENT_CAP)),
                    Map.entry("TRANSLUCENT_DISTANCE_BUFFER_BINDING", "6")
            );
            checkCompute("mesh_cmdgen.comp (no-subgroup)", "voxy:lod/mesh/mesh_cmdgen.comp", meshCmdGenDefs);
            if (cap.GL_KHR_shader_subgroup) {
                Map<String, String> sgDefs = new HashMap<>(meshCmdGenDefs);
                sgDefs.put("HAS_SUBGROUP", "");
                checkCompute("mesh_cmdgen.comp (subgroup)", "voxy:lod/mesh/mesh_cmdgen.comp", sgDefs);
            }
            Map<String, String> finalizeDefs = Map.ofEntries(
                    Map.entry("MAX_TASK_CHUNK", "65535"),
                    Map.entry("FAR_SOLID_BASE", Integer.toString(MeshViewport.FAR_SOLID_BASE)),
                    Map.entry("FAR_SOLID_CAP", Integer.toString(MeshViewport.FAR_SOLID_CAP)),
                    Map.entry("FAR_CUTOUT_BASE", Integer.toString(MeshViewport.FAR_CUTOUT_BASE)),
                    Map.entry("FAR_CUTOUT_CAP", Integer.toString(MeshViewport.FAR_CUTOUT_CAP)),
                    Map.entry("NEAR_OPAQUE_BASE", Integer.toString(MeshViewport.NEAR_OPAQUE_BASE)),
                    Map.entry("NEAR_OPAQUE_CAP", Integer.toString(MeshViewport.NEAR_OPAQUE_CAP)),
                    Map.entry("TEMPORAL_FAR_SOLID_BASE", Integer.toString(MeshViewport.TEMPORAL_FAR_SOLID_BASE)),
                    Map.entry("TEMPORAL_FAR_SOLID_CAP", Integer.toString(MeshViewport.TEMPORAL_FAR_SOLID_CAP)),
                    Map.entry("TEMPORAL_FAR_CUTOUT_BASE", Integer.toString(MeshViewport.TEMPORAL_FAR_CUTOUT_BASE)),
                    Map.entry("TEMPORAL_FAR_CUTOUT_CAP", Integer.toString(MeshViewport.TEMPORAL_FAR_CUTOUT_CAP)),
                    Map.entry("TEMPORAL_NEAR_BASE", Integer.toString(MeshViewport.TEMPORAL_NEAR_BASE)),
                    Map.entry("TEMPORAL_NEAR_CAP", Integer.toString(MeshViewport.TEMPORAL_NEAR_CAP)),
                    Map.entry("TRANSLUCENT_BASE", Integer.toString(MeshViewport.TRANSLUCENT_BASE)),
                    Map.entry("TRANSLUCENT_CAP", Integer.toString(MeshViewport.TRANSLUCENT_CAP))
            );
            checkCompute("mesh_finalize.comp (NV)", "voxy:lod/mesh/mesh_finalize.comp", finalizeDefs);
            Map<String, String> finalizeExtDefs = new HashMap<>(finalizeDefs);
            finalizeExtDefs.put("USE_EXT_MESH_SHADER", "");
            checkCompute("mesh_finalize.comp (EXT)", "voxy:lod/mesh/mesh_finalize.comp", finalizeExtDefs);

            checkCompute("mesh_buildtranslucents.comp", "voxy:lod/mesh/mesh_buildtranslucents.comp", Map.of(
                    "TRANSLUCENT_WRITE_BASE", "1024",
                    "TRANSLUCENT_DISTANCE_BUFFER_BINDING", "5",
                    "TRANSLUCENT_BASE", Integer.toString(MeshViewport.TRANSLUCENT_BASE),
                    "TRANSLUCENT_CAP", Integer.toString(MeshViewport.TRANSLUCENT_CAP)
            ));

            // 8. Upgraded MeshShaderBackend graphics variants live on GL_NV_mesh_shader
            assertEquals(cap.GL_NV_mesh_shader, ExtMeshShaderDispatch.isNvMeshShaderAvailable(),
                    "ExtMeshShaderDispatch NV availability mismatch");
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "ExtMeshShaderDispatch probe raised GL error");
            boolean hasBary = cap.GL_NV_fragment_shader_barycentric;
            boolean hasMinmax = cap.GL_ARB_texture_filter_minmax || cap.GL_EXT_texture_filter_minmax;
            if (hasMinmax) {
                verifyHardwareFilterMinmaxSampler();
            }
            if (ExtMeshShaderDispatch.isNvMeshShaderAvailable()) {
                checkMeshVariant("mesh Near Normal 32q", 32, true, false, false, false, false, true, false, false, hasMinmax);
                checkMeshVariant("mesh Far-Solid EarlyZ Normal 32q", 32, false, true, false, false, false, true, false, false, hasMinmax);
                checkMeshVariant("mesh Far-Cutout Normal 32q", 32, false, false, false, false, false, true, false, false, hasMinmax);
                checkMeshVariant("mesh Near Normal 32q ReverseZ", 32, true, false, false, false, true, true, hasBary, false, hasMinmax);
                checkMeshVariant("mesh Far-Solid EarlyZ Normal 32q ReverseZ+Bary", 32, false, true, false, false, true, true, hasBary, false, hasMinmax);
                checkMeshVariant("mesh Far-Solid EarlyZ Normal 16q+Bary", 16, false, true, false, false, false, true, hasBary, false, hasMinmax);
                checkMeshVariant("mesh Near Patched 32q+TAA+Bary", 32, true, false, true, true, false, true, hasBary, false, hasMinmax);
                checkMeshVariant("mesh Far-Solid Patched 32q+Bary", 32, false, true, true, false, false, true, hasBary, false, hasMinmax);
                checkMeshVariant("mesh Far-Cutout Patched 32q", 32, false, false, true, false, false, false, false, false, hasMinmax);
                if (hasBary) {
                    checkMeshVariant("mesh Near Normal 32q SingleTri", 32, true, false, false, false, false, true, true, true, hasMinmax);
                    checkMeshVariant("mesh Far-Solid Normal 32q SingleTri", 32, false, true, false, false, false, true, true, true, hasMinmax);
                    checkMeshVariant("mesh Near Patched 32q+TAA SingleTri", 32, true, false, true, true, false, true, true, true, hasMinmax);
                }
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
                + " EXT_texture_filter_minmax=" + exts.contains("GL_EXT_texture_filter_minmax")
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

    private static void checkGraphics(String name, String vertId, String fragId, Map<String, String> defs, boolean enforceIrisCeiling) {
        int prog = compileAndLinkGraphics(
                name,
                injectDefines(ShaderLoader.parse(vertId), defs),
                injectDefines(ShaderLoader.parse(fragId), defs)
        );
        assertBindingLimits(name, prog, enforceIrisCeiling);
        GL20C.glDeleteProgram(prog);
    }

    private static void checkAmdExtMeshVariant(String name, String meshId, Map<String, String> defs) {
        int ms = compileStage(name + " (mesh)", ShaderType.MESH.gl, injectDefines(ShaderLoader.parse(meshId), defs));
        int fs = compileStage(name + " (frag)", GL20C.GL_FRAGMENT_SHADER, injectDefines(ShaderLoader.parse("voxy:lod/gl46/quads.frag"), defs));
        int prog = GL20C.glCreateProgram();
        GL20C.glAttachShader(prog, ms);
        GL20C.glAttachShader(prog, fs);
        GL20C.glLinkProgram(prog);
        GL20C.glDetachShader(prog, ms);
        GL20C.glDetachShader(prog, fs);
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

    private static void checkAmdMeshSyntaxViaNvShim(String name, String meshId, Map<String, String> defs) {
        String src = injectDefines(ShaderLoader.parse(meshId), defs)
                .replace("GL_EXT_mesh_shader", "GL_NV_mesh_shader")
                .replace("local_size_x = 128", "local_size_x = 32")
                .replace("local_size_x = 64", "local_size_x = 32")
                .replace("perprimitiveEXT", "perprimitiveNV")
                .replace("gl_MeshVerticesEXT", "gl_MeshVerticesNV")
                .replaceAll("SetMeshOutputsEXT\\([^,]+,\\s*([^)]+)\\);", "if (gl_LocalInvocationIndex == 0u) gl_PrimitiveCountNV = ($1);")
                .replaceAll("gl_PrimitiveTriangleIndicesEXT\\[([^\\]]+)\\]\\s*=\\s*([^;]+);", "gl_PrimitiveIndicesNV[($1)*3u] = ($2).x;");
        int ms = compileStage(name, ShaderType.MESH.gl, src);
        GL20C.glDeleteShader(ms);
    }

    private static void verifyHardwareFilterMinmaxSampler() {
        while (GL11C.glGetError() != GL11C.GL_NO_ERROR) {}
        int tex = GL45C.glCreateTextures(GL11C.GL_TEXTURE_2D);
        int sampMax = GL33C.glGenSamplers();
        int sampMin = GL33C.glGenSamplers();
        int outBuf = GL45C.glCreateBuffers();
        int prog = 0;
        try {
            GL45C.glTextureStorage2D(tex, 1, GL30C.GL_R32F, 2, 2);
            GL45C.glTextureSubImage2D(tex, 0, 0, 0, 2, 2, GL11C.GL_RED, GL11C.GL_FLOAT, new float[]{0.2f, 0.9f, 0.4f, 0.6f});
            GL33C.glSamplerParameteri(sampMax, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR_MIPMAP_NEAREST);
            GL33C.glSamplerParameteri(sampMax, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GL33C.glSamplerParameteri(sampMax, 0x9366, 0x8008); // GL_TEXTURE_REDUCTION_MODE_ARB = GL_MAX
            GL33C.glSamplerParameteri(sampMin, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR_MIPMAP_NEAREST);
            GL33C.glSamplerParameteri(sampMin, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GL33C.glSamplerParameteri(sampMin, 0x9366, 0x8007); // GL_TEXTURE_REDUCTION_MODE_ARB = GL_MIN

            GL45C.glNamedBufferStorage(outBuf, 8L, GL44C.GL_DYNAMIC_STORAGE_BIT);
            String cs = """
                    #version 460 core
                    layout(local_size_x = 1) in;
                    layout(binding = 0) uniform sampler2D sMax;
                    layout(binding = 1) uniform sampler2D sMin;
                    layout(binding = 0, std430) writeonly buffer Out { float res[2]; };
                    void main() {
                        res[0] = textureLod(sMax, vec2(0.5, 0.5), 0.0).r;
                        res[1] = textureLod(sMin, vec2(0.5, 0.5), 0.0).r;
                    }
                    """;
            prog = compileAndLinkCompute("filter_minmax_probe", cs);
            GL20C.glUseProgram(prog);
            GL45C.glBindTextureUnit(0, tex);
            GL33C.glBindSampler(0, sampMax);
            GL45C.glBindTextureUnit(1, tex);
            GL33C.glBindSampler(1, sampMin);
            GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, 0, outBuf);
            GL43C.glDispatchCompute(1, 1, 1);
            GL42C.glMemoryBarrier(GL43C.GL_SHADER_STORAGE_BARRIER_BIT | GL42C.GL_BUFFER_UPDATE_BARRIER_BIT);
            float[] out = new float[2];
            GL45C.glGetNamedBufferSubData(outBuf, 0L, out);
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError(), "ARB_texture_filter_minmax GPU probe raised GL error");
            assertEquals(0.9f, out[0], 1e-5f, "ARB_texture_filter_minmax GL_MAX mismatch");
            assertEquals(0.2f, out[1], 1e-5f, "ARB_texture_filter_minmax GL_MIN mismatch");
        } finally {
            GL33C.glBindSampler(0, 0);
            GL33C.glBindSampler(1, 0);
            GL45C.glBindTextureUnit(0, 0);
            GL45C.glBindTextureUnit(1, 0);
            if (prog != 0) GL20C.glDeleteProgram(prog);
            GL15C.glDeleteBuffers(outBuf);
            GL33C.glDeleteSamplers(sampMax);
            GL33C.glDeleteSamplers(sampMin);
            GL11C.glDeleteTextures(tex);
        }
    }

    private static void checkMeshVariant(
            String name,
            int quads,
            boolean checkDepthBound,
            boolean farSolidEarlyZ,
            boolean patched,
            boolean taaPatch,
            boolean reverseZ,
            boolean subpixelCull,
            boolean barycentricUv,
            boolean singleTri,
            boolean hizMinmax
    ) {
        Map<String, String> common = new HashMap<>();
        common.put("MESHLET_QUADS", Integer.toString(quads));
        common.put("MESHLET_VERTICES", Integer.toString(singleTri ? quads * 3 : quads * 4));
        common.put("MESHLET_PRIMITIVES", Integer.toString(singleTri ? quads : quads * 2));
        common.put("MAX_TASK_CHUNK", "65535");
        if (checkDepthBound) common.put("CHECK_DEPTH_BOUND", "");
        if (farSolidEarlyZ) common.put("FAR_SOLID_EARLYZ", "");
        if (reverseZ) common.put("USE_REVERSE_Z", "");
        if (subpixelCull) common.put("SUBPIXEL_CULL", "");
        if (barycentricUv) common.put("USE_BARYCENTRIC_UV", "");
        if (singleTri) common.put("USE_SINGLE_TRI", "");
        if (hizMinmax) common.put("USE_HIZ_MINMAX", "");
        if (patched) {
            common.put("PATCHED_SHADER", "");
            common.put("PATCHED_SHADER_ALLOW_DERIVATIVES", "");
        }
        if (taaPatch) common.put("TAA_PATCH", "");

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
