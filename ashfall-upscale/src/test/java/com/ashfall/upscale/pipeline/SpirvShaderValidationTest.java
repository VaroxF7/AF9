package com.ashfall.upscale.pipeline;

import com.ashfall.upscale.fsr.PureVulkanFsrFallback;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Validates that every GLSL 4.60 compute shader in {@code ashfall-upscale} compiles cleanly
 * to Vulkan 1.2 / SPIR-V 1.5 binary words using {@code lwjgl-shaderc} at build/test time.
 */
class SpirvShaderValidationTest {

    @ParameterizedTest
    @ValueSource(strings = {
            ShaderCompiler.MOTION_VECTORS_COMP,
            ShaderCompiler.REACTIVE_MASK_COMP,
            ShaderCompiler.FSR_FALLBACK_UPSCALE_COMP,
            ShaderCompiler.FSR_FALLBACK_RCAS_COMP
    })
    void allComputeShadersCompileToValidSpirv(String shaderFile) {
        byte[] spirv = ShaderCompiler.compileComputeResource(shaderFile);
        assertNotNull(spirv, "SPIR-V output was null for " + shaderFile);
        assertTrue(spirv.length >= 100, "SPIR-V output suspiciously small for " + shaderFile + ": " + spirv.length);
        assertEquals(0, spirv.length % 4, "SPIR-V byte length must be 4-byte word aligned");

        int magic = (spirv[0] & 0xFF)
                | ((spirv[1] & 0xFF) << 8)
                | ((spirv[2] & 0xFF) << 16)
                | ((spirv[3] & 0xFF) << 24);
        assertEquals(ShaderCompiler.SPIRV_MAGIC, magic, "Invalid SPIR-V magic word for " + shaderFile);
    }

    @Test
    void pureVulkanFallbackProbeValidatesShaders() {
        try (PureVulkanFsrFallback fallback = new PureVulkanFsrFallback()) {
            IVulkanUpscaler.ProbeResult result = fallback.probe(null);
            assertTrue(result.supported(), "Fallback probe failed: " + result.reason());
            assertEquals(UpscaleBackendType.PURE_VULKAN_FALLBACK, result.detectedBackend());
            assertNotNull(fallback.upscaleSpirv());
            assertNotNull(fallback.rcasSpirv());
            assertTrue(fallback.upscaleSpirv().length > 100);
            assertTrue(fallback.rcasSpirv().length > 100);
        }
    }
}
