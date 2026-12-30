package com.ashfall.upscale.fsr;

import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.ShaderCompiler;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPushConstantRange;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

/**
 * Clean-room pure-Vulkan SPIR-V compute fallback upscaler (Edge-Aware Lanczos-2 + RCAS)
 * used whenever neither AMD FidelityFX native libraries nor NVIDIA Streamline are present
 * (e.g. macOS/MoltenVK, Linux without FFX .so, or offline development).
 */
public final class PureVulkanFsrFallback implements IVulkanUpscaler {

    private static final int WORKGROUP_SIZE = 8;

    private byte[] upscaleSpirv;
    private byte[] rcasSpirv;
    private VulkanDeviceHandles handles;
    private VkDevice lwjglDevice;

    private long descriptorSetLayout = VK10.VK_NULL_HANDLE;
    private long upscalePipelineLayout = VK10.VK_NULL_HANDLE;
    private long rcasPipelineLayout = VK10.VK_NULL_HANDLE;
    private long upscalePipeline = VK10.VK_NULL_HANDLE;
    private long rcasPipeline = VK10.VK_NULL_HANDLE;

    private int renderWidth;
    private int renderHeight;
    private int displayWidth;
    private int displayHeight;
    private boolean initialized = false;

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
        this.handles = handles;
        return ProbeResult.supported(UpscaleBackendType.PURE_VULKAN_FALLBACK, "1.0-spirv",
                "Validated SPIR-V compute fallback (" + upscaleSpirv.length + "+" + rcasSpirv.length + " bytes)");
    }

    /** Optional hook allowing the host renderer to attach its LWJGL {@link VkDevice} wrapper. */
    public void attachLwjglDevice(VkDevice device) {
        this.lwjglDevice = device;
    }

    @Override
    public void resize(int renderWidth, int renderHeight, int displayWidth, int displayHeight, UpscaleQuality quality) {
        this.renderWidth = renderWidth;
        this.renderHeight = renderHeight;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        if (!initialized && lwjglDevice != null && upscaleSpirv != null && rcasSpirv != null) {
            buildVulkanComputePipelines(lwjglDevice);
        }
        this.initialized = true;
    }

    @Override
    public DispatchMetrics dispatch(UpscaleFrameInputs inputs) {
        if (!initialized || inputs == null || !inputs.hasRequiredTargets()) {
            return DispatchMetrics.skipped(UpscaleBackendType.PURE_VULKAN_FALLBACK);
        }
        long startNs = System.nanoTime();
        if (lwjglDevice != null && upscalePipeline != VK10.VK_NULL_HANDLE) {
            VkCommandBuffer cmd = new VkCommandBuffer(inputs.vkCommandBuffer(), lwjglDevice);
            int groupsX = (inputs.displayWidth() + WORKGROUP_SIZE - 1) / WORKGROUP_SIZE;
            int groupsY = (inputs.displayHeight() + WORKGROUP_SIZE - 1) / WORKGROUP_SIZE;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                // Push constants for upscale pass: uvec2 renderSize, uvec2 displaySize, vec2 jitter
                ByteBuffer pc = stack.malloc(24);
                pc.putInt(inputs.renderWidth());
                pc.putInt(inputs.renderHeight());
                pc.putInt(inputs.displayWidth());
                pc.putInt(inputs.displayHeight());
                pc.putFloat(inputs.jitterOffsetX());
                pc.putFloat(inputs.jitterOffsetY());
                pc.flip();

                VK10.vkCmdBindPipeline(cmd, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, upscalePipeline);
                VK10.vkCmdPushConstants(cmd, upscalePipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, pc);
                VK10.vkCmdDispatch(cmd, groupsX, groupsY, 1);

                if (inputs.enableSharpening() && rcasPipeline != VK10.VK_NULL_HANDLE) {
                    ByteBuffer rcasPc = stack.malloc(16);
                    rcasPc.putInt(inputs.displayWidth());
                    rcasPc.putInt(inputs.displayHeight());
                    rcasPc.putFloat(Math.max(0.0f, Math.min(1.0f, inputs.sharpness())));
                    rcasPc.putFloat(0.0f);
                    rcasPc.flip();
                    VK10.vkCmdBindPipeline(cmd, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, rcasPipeline);
                    VK10.vkCmdPushConstants(cmd, rcasPipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, rcasPc);
                    VK10.vkCmdDispatch(cmd, groupsX, groupsY, 1);
                }
            }
        }
        double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
        return new DispatchMetrics(true, elapsedMs, UpscaleBackendType.PURE_VULKAN_FALLBACK);
    }

    private void buildVulkanComputePipelines(VkDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(2, stack);
            bindings.get(0)
                    .binding(0)
                    .descriptorType(VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(1)
                    .stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT);
            bindings.get(1)
                    .binding(1)
                    .descriptorType(VK10.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE)
                    .descriptorCount(1)
                    .stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT);

            VkDescriptorSetLayoutCreateInfo dslInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack)
                    .sType$Default()
                    .pBindings(bindings);
            LongBuffer pDsl = stack.mallocLong(1);
            if (VK10.vkCreateDescriptorSetLayout(device, dslInfo, null, pDsl) != VK10.VK_SUCCESS) {
                return;
            }
            this.descriptorSetLayout = pDsl.get(0);

            this.upscalePipelineLayout = createPipelineLayout(device, stack, descriptorSetLayout, 24);
            this.rcasPipelineLayout = createPipelineLayout(device, stack, descriptorSetLayout, 16);
            this.upscalePipeline = createComputePipeline(device, stack, upscaleSpirv, upscalePipelineLayout);
            this.rcasPipeline = createComputePipeline(device, stack, rcasSpirv, rcasPipelineLayout);
        }
    }

    private static long createPipelineLayout(VkDevice device, MemoryStack stack, long setLayout, int pushConstantBytes) {
        VkPushConstantRange.Buffer range = VkPushConstantRange.calloc(1, stack)
                .stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT)
                .offset(0)
                .size(pushConstantBytes);
        VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack)
                .sType$Default()
                .pSetLayouts(stack.longs(setLayout))
                .pPushConstantRanges(range);
        LongBuffer pLayout = stack.mallocLong(1);
        if (VK10.vkCreatePipelineLayout(device, info, null, pLayout) != VK10.VK_SUCCESS) {
            return VK10.VK_NULL_HANDLE;
        }
        return pLayout.get(0);
    }

    private static long createComputePipeline(VkDevice device, MemoryStack stack, byte[] spirv, long layout) {
        if (layout == VK10.VK_NULL_HANDLE) {
            return VK10.VK_NULL_HANDLE;
        }
        ByteBuffer code = ByteBuffer.allocateDirect(spirv.length);
        code.put(spirv).flip();

        VkShaderModuleCreateInfo moduleInfo = VkShaderModuleCreateInfo.calloc(stack)
                .sType$Default()
                .pCode(code);
        LongBuffer pModule = stack.mallocLong(1);
        if (VK10.vkCreateShaderModule(device, moduleInfo, null, pModule) != VK10.VK_SUCCESS) {
            return VK10.VK_NULL_HANDLE;
        }
        long shaderModule = pModule.get(0);
        try {
            VkPipelineShaderStageCreateInfo stage = VkPipelineShaderStageCreateInfo.calloc(stack)
                    .sType$Default()
                    .stage(VK10.VK_SHADER_STAGE_COMPUTE_BIT)
                    .module(shaderModule)
                    .pName(stack.UTF8("main"));
            VkComputePipelineCreateInfo.Buffer cpInfo = VkComputePipelineCreateInfo.calloc(1, stack)
                    .sType$Default()
                    .stage(stage)
                    .layout(layout);
            LongBuffer pPipeline = stack.mallocLong(1);
            if (VK10.vkCreateComputePipelines(device, VK10.VK_NULL_HANDLE, cpInfo, null, pPipeline) != VK10.VK_SUCCESS) {
                return VK10.VK_NULL_HANDLE;
            }
            return pPipeline.get(0);
        } finally {
            VK10.vkDestroyShaderModule(device, shaderModule, null);
        }
    }

    public byte[] upscaleSpirv() {
        return upscaleSpirv;
    }

    public byte[] rcasSpirv() {
        return rcasSpirv;
    }

    public int renderWidth() {
        return renderWidth;
    }

    public int renderHeight() {
        return renderHeight;
    }

    public int displayWidth() {
        return displayWidth;
    }

    public int displayHeight() {
        return displayHeight;
    }

    @Override
    public void close() {
        if (lwjglDevice != null) {
            if (upscalePipeline != VK10.VK_NULL_HANDLE) {
                VK10.vkDestroyPipeline(lwjglDevice, upscalePipeline, null);
                upscalePipeline = VK10.VK_NULL_HANDLE;
            }
            if (rcasPipeline != VK10.VK_NULL_HANDLE) {
                VK10.vkDestroyPipeline(lwjglDevice, rcasPipeline, null);
                rcasPipeline = VK10.VK_NULL_HANDLE;
            }
            if (upscalePipelineLayout != VK10.VK_NULL_HANDLE) {
                VK10.vkDestroyPipelineLayout(lwjglDevice, upscalePipelineLayout, null);
                upscalePipelineLayout = VK10.VK_NULL_HANDLE;
            }
            if (rcasPipelineLayout != VK10.VK_NULL_HANDLE) {
                VK10.vkDestroyPipelineLayout(lwjglDevice, rcasPipelineLayout, null);
                rcasPipelineLayout = VK10.VK_NULL_HANDLE;
            }
            if (descriptorSetLayout != VK10.VK_NULL_HANDLE) {
                VK10.vkDestroyDescriptorSetLayout(lwjglDevice, descriptorSetLayout, null);
                descriptorSetLayout = VK10.VK_NULL_HANDLE;
            }
        }
        initialized = false;
    }
}
