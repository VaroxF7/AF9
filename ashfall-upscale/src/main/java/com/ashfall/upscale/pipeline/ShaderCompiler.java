package com.ashfall.upscale.pipeline;

import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Clean-room GLSL 4.60 -> SPIR-V 1.5 compute shader compiler & validator backed by
 * LWJGL {@code lwjgl-shaderc} (no external Vulkan SDK binaries required).
 */
public final class ShaderCompiler {

    public static final String SHADER_ROOT = "assets/ashfall_upscale/shaders/compute/";

    public static final String MOTION_VECTORS_COMP = "motion_vectors.comp";
    public static final String REACTIVE_MASK_COMP = "reactive_mask.comp";
    public static final String FSR_FALLBACK_UPSCALE_COMP = "fsr_fallback_upscale.comp";
    public static final String FSR_FALLBACK_RCAS_COMP = "fsr_fallback_rcas.comp";

    public static final int SPIRV_MAGIC = 0x07230203;

    private static final Map<String, byte[]> CACHE = new ConcurrentHashMap<>();

    private ShaderCompiler() {
    }

    /**
     * Loads and compiles a bundled compute shader resource from {@link #SHADER_ROOT} to SPIR-V bytecode.
     */
    public static byte[] compileComputeResource(String fileName) {
        return CACHE.computeIfAbsent(fileName, key -> {
            String path = SHADER_ROOT + key;
            String source = readClasspathResource(path);
            return compileComputeGlsl(source, key);
        });
    }

    /**
     * Compiles GLSL 4.60 compute shader source into validated Vulkan 1.2 / SPIR-V 1.5 binary words.
     */
    public static byte[] compileComputeGlsl(String glslSource, String sourceName) {
        long compiler = Shaderc.shaderc_compiler_initialize();
        if (compiler == 0L) {
            throw new IllegalStateException("Failed to initialize lwjgl-shaderc compiler");
        }
        long options = Shaderc.shaderc_compile_options_initialize();
        long result = 0L;
        try {
            Shaderc.shaderc_compile_options_set_target_env(
                    options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
            Shaderc.shaderc_compile_options_set_target_spirv(options, Shaderc.shaderc_spirv_version_1_5);
            Shaderc.shaderc_compile_options_set_optimization_level(
                    options, Shaderc.shaderc_optimization_level_performance);
            Shaderc.shaderc_compile_options_set_source_language(
                    options, Shaderc.shaderc_source_language_glsl);

            result = Shaderc.shaderc_compile_into_spv(
                    compiler,
                    glslSource,
                    Shaderc.shaderc_compute_shader,
                    sourceName,
                    "main",
                    options
            );
            if (result == 0L) {
                throw new IllegalStateException("shaderc returned null result for " + sourceName);
            }
            int status = Shaderc.shaderc_result_get_compilation_status(result);
            if (status != Shaderc.shaderc_compilation_status_success) {
                String err = Shaderc.shaderc_result_get_error_message(result);
                throw new IllegalStateException("SPIR-V compilation failed for " + sourceName
                        + " (status=" + status + "): " + err);
            }
            ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
            if (bytes == null || bytes.remaining() < 20 || (bytes.remaining() % 4) != 0) {
                throw new IllegalStateException("Invalid SPIR-V output length for " + sourceName);
            }
            byte[] out = new byte[bytes.remaining()];
            bytes.get(out);
            int magic = (out[0] & 0xFF)
                    | ((out[1] & 0xFF) << 8)
                    | ((out[2] & 0xFF) << 16)
                    | ((out[3] & 0xFF) << 24);
            if (magic != SPIRV_MAGIC) {
                throw new IllegalStateException(String.format(
                        "Invalid SPIR-V magic 0x%08X for %s", magic, sourceName));
            }
            return out;
        } finally {
            if (result != 0L) {
                Shaderc.shaderc_result_release(result);
            }
            if (options != 0L) {
                Shaderc.shaderc_compile_options_release(options);
            }
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    private static String readClasspathResource(String resourcePath) {
        ClassLoader cl = ShaderCompiler.class.getClassLoader();
        try (InputStream is = cl.getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IllegalStateException("Compute shader resource not found: " + resourcePath);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read compute shader resource: " + resourcePath, e);
        }
    }
}
