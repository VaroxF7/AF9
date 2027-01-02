package com.ashfall.lod.vk;

import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.util.shaderc.ShadercIncludeResolve;
import org.lwjgl.util.shaderc.ShadercIncludeResult;
import org.lwjgl.util.shaderc.ShadercIncludeResultRelease;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Clean-room build-time &amp; runtime GLSL 4.60 -&gt; SPIR-V 1.5 compiler powered by
 * {@code org.lwjgl.util.shaderc.Shaderc} — requires ZERO external Vulkan SDK or {@code glslc}.
 */
public final class ShaderCompiler implements AutoCloseable {

    public static final String SHADER_RESOURCE_PREFIX = "assets/ashfall_lod/shaders/";

    /** All 10 executable Vulkan shader stages shipped by {@code ashfall_lod}. */
    public static final List<ShaderEntry> ALL_SHADERS = List.of(
            new ShaderEntry("mesh_cull.task", Shaderc.shaderc_task_shader),
            new ShaderEntry("mesh_emit.mesh", Shaderc.shaderc_mesh_shader),
            new ShaderEntry("mesh_shade.frag", Shaderc.shaderc_fragment_shader),
            new ShaderEntry("visbuf.vert", Shaderc.shaderc_vertex_shader),
            new ShaderEntry("visbuf.frag", Shaderc.shaderc_fragment_shader),
            new ShaderEntry("visbuf_resolve.comp", Shaderc.shaderc_compute_shader),
            new ShaderEntry("indirect_cull.comp", Shaderc.shaderc_compute_shader),
            new ShaderEntry("indirect.vert", Shaderc.shaderc_vertex_shader),
            new ShaderEntry("hiz_downsample.comp", Shaderc.shaderc_compute_shader),
            new ShaderEntry("lod_clouds.comp", Shaderc.shaderc_compute_shader)
    );

    private final long compilerHandle;
    private final Map<String, byte[]> spirvCache = new ConcurrentHashMap<>();

    public ShaderCompiler() {
        this.compilerHandle = Shaderc.shaderc_compiler_initialize();
        if (this.compilerHandle == 0L) {
            throw new IllegalStateException("Failed to initialize LWJGL shaderc compiler");
        }
    }

    /**
     * Compiles a classpath shader resource (under {@value #SHADER_RESOURCE_PREFIX}) into validated
     * Vulkan 1.2 / SPIR-V 1.5 bytecode.
     */
    public byte[] compileResource(String shaderFileName, int shadercKind) throws IOException {
        return compileResource(shaderFileName, shadercKind, Map.of());
    }

    /** @param mesh a mesh shader, otherwise a fragment shader */
    public byte[] compileTerrain(String name, String source, boolean mesh) {
        return compileGlsl(name, source, mesh ? Shaderc.shaderc_mesh_shader : Shaderc.shaderc_fragment_shader, Map.of());
    }

    public byte[] compileCompute(String shaderFileName, Map<String, String> macros) throws IOException {
        return compileResource(shaderFileName, Shaderc.shaderc_compute_shader, macros);
    }

    public byte[] compileResource(String shaderFileName, int shadercKind, Map<String, String> macros) throws IOException {
        String cacheKey = shaderFileName + "#" + macros;
        byte[] cached = spirvCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        String source = loadClasspathResource(SHADER_RESOURCE_PREFIX + shaderFileName);
        byte[] spirv = compileGlsl(shaderFileName, source, shadercKind, macros);
        spirvCache.put(cacheKey, spirv);
        return spirv;
    }

    /**
     * Compiles GLSL 4.60 source string directly to SPIR-V 1.5 targeting Vulkan 1.2.
     */
    public byte[] compileGlsl(String fileName, String glslSource, int shadercKind, Map<String, String> macros) {
        long options = Shaderc.shaderc_compile_options_initialize();
        if (options == 0L) {
            throw new IllegalStateException("Failed to initialize shaderc compile options");
        }

        ShadercIncludeResolve resolver = ShadercIncludeResolve.create(
                (userData, requestedSourcePtr, type, requestingSourcePtr, includeDepth) -> {
                    String requested = MemoryUtil.memUTF8(requestedSourcePtr);
                    ShadercIncludeResult result = ShadercIncludeResult.calloc();
                    try {
                        String content = loadClasspathResource(SHADER_RESOURCE_PREFIX + requested);
                        ByteBuffer nameBuf = MemoryUtil.memUTF8(requested);
                        ByteBuffer contentBuf = MemoryUtil.memUTF8(content, false);
                        result.source_name(nameBuf);
                        result.content(contentBuf);
                    } catch (IOException e) {
                        ByteBuffer emptyName = MemoryUtil.memUTF8("", false);
                        ByteBuffer errBuf = MemoryUtil.memUTF8("Include not found: " + requested + " (" + e.getMessage() + ")", false);
                        result.source_name(emptyName);
                        result.content(errBuf);
                    }
                    return result.address();
                }
        );

        ShadercIncludeResultRelease releaser = ShadercIncludeResultRelease.create((userData, includeResultPtr) -> {
            // Free by address. result.content() looks for a closing zero to find the length, but the text
            // has none (shaderc gets the length), so it can read past the end and crash the whole game.
            MemoryUtil.nmemFree(MemoryUtil.memGetAddress(includeResultPtr + ShadercIncludeResult.SOURCE_NAME));
            MemoryUtil.nmemFree(MemoryUtil.memGetAddress(includeResultPtr + ShadercIncludeResult.CONTENT));
            MemoryUtil.nmemFree(includeResultPtr);
        });

        try {
            Shaderc.shaderc_compile_options_set_target_env(
                    options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
            Shaderc.shaderc_compile_options_set_target_spirv(options, Shaderc.shaderc_spirv_version_1_5);
            Shaderc.shaderc_compile_options_set_optimization_level(
                    options, Shaderc.shaderc_optimization_level_performance);
            Shaderc.shaderc_compile_options_set_include_callbacks(options, resolver, releaser, 0L);

            for (Map.Entry<String, String> m : macros.entrySet()) {
                Shaderc.shaderc_compile_options_add_macro_definition(options, m.getKey(), m.getValue());
            }

            long result = Shaderc.shaderc_compile_into_spv(
                    compilerHandle, glslSource, shadercKind, fileName, "main", options);
            try {
                int status = Shaderc.shaderc_result_get_compilation_status(result);
                if (status != Shaderc.shaderc_compilation_status_success) {
                    String err = Shaderc.shaderc_result_get_error_message(result);
                    throw new ShaderCompilationException(
                            "SPIR-V compilation failed for " + fileName + " (status=" + status + "):\n" + err);
                }
                ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
                if (bytes == null || bytes.remaining() < 20) {
                    throw new ShaderCompilationException("Empty SPIR-V output for " + fileName);
                }
                // Verify SPIR-V magic word 0x07230203 (little-endian)
                byte[] out = new byte[bytes.remaining()];
                bytes.get(out);
                int magic = (out[0] & 0xFF)
                        | ((out[1] & 0xFF) << 8)
                        | ((out[2] & 0xFF) << 16)
                        | ((out[3] & 0xFF) << 24);
                if (magic != 0x07230203) {
                    throw new ShaderCompilationException(
                            "Invalid SPIR-V magic for " + fileName + ": 0x" + Integer.toHexString(magic));
                }
                return out;
            } finally {
                Shaderc.shaderc_result_release(result);
            }
        } finally {
            Shaderc.shaderc_compile_options_release(options);
            resolver.free();
            releaser.free();
        }
    }

    private static String loadClasspathResource(String resourcePath) throws IOException {
        try (InputStream is = ShaderCompiler.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IOException("Classpath resource not found: " + resourcePath);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public void close() {
        Shaderc.shaderc_compiler_release(compilerHandle);
    }

    public record ShaderEntry(String fileName, int shadercKind) {}

    public static final class ShaderCompilationException extends RuntimeException {
        public ShaderCompilationException(String message) {
            super(message);
        }
    }
}
