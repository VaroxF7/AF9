package com.ashfall.upscale.fsr;

import com.ashfall.upscale.pipeline.ComputePass;
import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.ShaderCompiler;
import com.ashfall.upscale.pipeline.StorageImage;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import com.ashfall.upscale.pipeline.VulkanRuntime;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.nio.ByteBuffer;

/**
 * Clean-room pure-Vulkan SPIR-V compute fallback upscaler (Edge-Aware Lanczos-2 + RCAS)
 * used whenever neither AMD FidelityFX native libraries nor NVIDIA Streamline are present
 * (e.g. macOS/MoltenVK, Linux, or offline development).
 */
public final class PureVulkanFsrFallback implements IVulkanUpscaler {

    private static final int[] BINDINGS = {
            VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,
            VK12.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE
    };

    private byte[] upscaleSpirv;
    private byte[] rcasSpirv;
    private ComputePass upscalePass;
    private ComputePass rcasPass;
    private StorageImage upscaled;

    @Override
    public UpscaleBackendType backendType() {
        return UpscaleBackendType.PURE_VULKAN_FALLBACK;
    }

    @Override
    public String providerName() {
        return "Ashfall Pure-Vulkan Spatial + RCAS Fallback";
    }

    @Override
    public ProbeResult probe(VulkanDeviceHandles handles) {
        try {
            // Compile and validate both compute shaders via lwjgl-shaderc on probe
            this.upscaleSpirv = ShaderCompiler.compileComputeResource(ShaderCompiler.FSR_FALLBACK_UPSCALE_COMP);
            this.rcasSpirv = ShaderCompiler.compileComputeResource(ShaderCompiler.FSR_FALLBACK_RCAS_COMP);
        } catch (Throwable t) {
            return ProbeResult.unsupported(UpscaleBackendType.PURE_VULKAN_FALLBACK,
                    "SPIR-V compute compilation failed: " + t.getMessage());
        }
        return ProbeResult.supported(UpscaleBackendType.PURE_VULKAN_FALLBACK, "1.0-spirv",
                "Validated SPIR-V compute fallback (" + upscaleSpirv.length + "+" + rcasSpirv.length + " bytes)");
    }

    @Override
    public void resize(int renderWidth, int renderHeight, int displayWidth, int displayHeight, UpscaleQuality quality) {
        VulkanDevice device = VulkanRuntime.device();
        if (device == null || upscaleSpirv == null || rcasSpirv == null) {
            return;
        }
        if (upscalePass == null) {
            upscalePass = new ComputePass(device.vkDevice(), upscaleSpirv, 24, BINDINGS);
            rcasPass = new ComputePass(device.vkDevice(), rcasSpirv, 16, BINDINGS);
        }
        if (upscaled == null || !upscaled.matches(displayWidth, displayHeight)) {
            if (upscaled != null) {
                upscaled.release();
            }
            upscaled = new StorageImage(device, VK12.VK_FORMAT_R16G16B16A16_SFLOAT, displayWidth, displayHeight);
        }
    }

    @Override
    public DispatchMetrics dispatch(UpscaleFrameInputs inputs) {
        if (inputs == null || !inputs.hasRequiredTargets() || upscalePass == null
                || !upscaled.matches(inputs.displayWidth(), inputs.displayHeight())) {
            return DispatchMetrics.skipped(UpscaleBackendType.PURE_VULKAN_FALLBACK);
        }
        VkCommandBuffer cmd = new VkCommandBuffer(inputs.vkCommandBuffer(), VulkanRuntime.device().vkDevice());
        int width = inputs.displayWidth();
        int height = inputs.displayHeight();
        upscaled.prepare(cmd);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer upscaleParams = stack.malloc(24);
            upscaleParams.putInt(inputs.renderWidth()).putInt(inputs.renderHeight())
                    .putInt(width).putInt(height)
                    .putFloat(inputs.jitterOffsetX()).putFloat(inputs.jitterOffsetY()).flip();
            upscalePass.dispatch(cmd, width, height, upscaleParams,
                    ComputePass.Binding.image(inputs.colorInput().vkImageView()),
                    ComputePass.Binding.image(upscaled.view()));
            ComputePass.fullBarrier(cmd);

            // The sharpening pass also writes the final image; with sharpness 0 it is a plain copy.
            float sharpness = inputs.enableSharpening() ? Math.clamp(inputs.sharpness(), 0.0f, 1.0f) : 0.0f;
            ByteBuffer rcasParams = stack.malloc(16);
            rcasParams.putInt(width).putInt(height).putFloat(sharpness).putFloat(0.0f).flip();
            rcasPass.dispatch(cmd, width, height, rcasParams,
                    ComputePass.Binding.image(upscaled.view()),
                    ComputePass.Binding.image(inputs.outputColor().vkImageView()));
        }
        return new DispatchMetrics(true, 0.0, UpscaleBackendType.PURE_VULKAN_FALLBACK);
    }

    public byte[] upscaleSpirv() {
        return upscaleSpirv;
    }

    public byte[] rcasSpirv() {
        return rcasSpirv;
    }

    @Override
    public void close() {
        if (upscalePass != null) {
            upscalePass.release();
            rcasPass.release();
            upscalePass = null;
            rcasPass = null;
        }
        if (upscaled != null) {
            upscaled.release();
            upscaled = null;
        }
    }
}
