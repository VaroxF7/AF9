package com.ashfall.upscale.pipeline;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkMemoryBarrier;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPushConstantRange;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

/**
 * One compute shader with everything needed to run it once per frame: pipeline, descriptor sets and a
 * nearest-neighbour sampler. Binding types are given in binding order (0, 1, 2, ...).
 */
public final class ComputePass {

    private static final int WORKGROUP_SIZE = 8;
    /** The game keeps two frames in flight; four sets leave a safe margin before one is rewritten. */
    private static final int SET_RING = 4;

    /** What to bind: an image view, or a buffer range. */
    public record Binding(long imageView, long buffer, long offset, long range) {
        public static Binding image(long imageView) {
            return new Binding(imageView, 0L, 0L, 0L);
        }

        public static Binding buffer(long buffer, long offset, long range) {
            return new Binding(0L, buffer, offset, range);
        }
    }

    private final VkDevice device;
    private final int[] descriptorTypes;
    private long sampler;
    private long setLayout;
    private long pipelineLayout;
    private long pipeline;
    private long descriptorPool;
    private final long[] sets = new long[SET_RING];
    private int nextSet;

    public ComputePass(VkDevice device, byte[] spirv, int pushConstantBytes, int... descriptorTypes) {
        this.device = device;
        this.descriptorTypes = descriptorTypes.clone();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            create(stack, spirv, pushConstantBytes);
        } catch (RuntimeException e) {
            destroy();
            throw e;
        }
    }

    private void create(MemoryStack stack, byte[] spirv, int pushConstantBytes) {
        LongBuffer handle = stack.mallocLong(1);

        VkSamplerCreateInfo samplerInfo = VkSamplerCreateInfo.calloc(stack).sType$Default()
                .addressModeU(VK12.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                .addressModeV(VK12.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                .addressModeW(VK12.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE);
        StorageImage.check(VK12.vkCreateSampler(device, samplerInfo, null, handle), "vkCreateSampler");
        sampler = handle.get(0);

        int count = descriptorTypes.length;
        VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(count, stack);
        VkDescriptorPoolSize.Buffer poolSizes = VkDescriptorPoolSize.calloc(count, stack);
        for (int i = 0; i < count; i++) {
            bindings.get(i).binding(i).descriptorType(descriptorTypes[i]).descriptorCount(1)
                    .stageFlags(VK12.VK_SHADER_STAGE_COMPUTE_BIT);
            poolSizes.get(i).type(descriptorTypes[i]).descriptorCount(SET_RING);
        }
        VkDescriptorSetLayoutCreateInfo layoutInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
                .pBindings(bindings);
        StorageImage.check(VK12.vkCreateDescriptorSetLayout(device, layoutInfo, null, handle),
                "vkCreateDescriptorSetLayout");
        setLayout = handle.get(0);

        VkDescriptorPoolCreateInfo poolInfo = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
                .maxSets(SET_RING)
                .pPoolSizes(poolSizes);
        StorageImage.check(VK12.vkCreateDescriptorPool(device, poolInfo, null, handle), "vkCreateDescriptorPool");
        descriptorPool = handle.get(0);

        LongBuffer layouts = stack.mallocLong(SET_RING);
        for (int i = 0; i < SET_RING; i++) {
            layouts.put(i, setLayout);
        }
        LongBuffer pSets = stack.mallocLong(SET_RING);
        VkDescriptorSetAllocateInfo setInfo = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                .descriptorPool(descriptorPool)
                .pSetLayouts(layouts);
        StorageImage.check(VK12.vkAllocateDescriptorSets(device, setInfo, pSets), "vkAllocateDescriptorSets");
        pSets.get(sets);

        VkPipelineLayoutCreateInfo pipelineLayoutInfo = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                .pSetLayouts(stack.longs(setLayout));
        if (pushConstantBytes > 0) {
            pipelineLayoutInfo.pPushConstantRanges(VkPushConstantRange.calloc(1, stack)
                    .stageFlags(VK12.VK_SHADER_STAGE_COMPUTE_BIT)
                    .size(pushConstantBytes));
        }
        StorageImage.check(VK12.vkCreatePipelineLayout(device, pipelineLayoutInfo, null, handle),
                "vkCreatePipelineLayout");
        pipelineLayout = handle.get(0);

        ByteBuffer code = MemoryUtil.memAlloc(spirv.length);
        long shaderModule;
        try {
            code.put(spirv).flip();
            VkShaderModuleCreateInfo moduleInfo = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code);
            StorageImage.check(VK12.vkCreateShaderModule(device, moduleInfo, null, handle), "vkCreateShaderModule");
            shaderModule = handle.get(0);
        } finally {
            MemoryUtil.memFree(code);
        }
        try {
            VkComputePipelineCreateInfo.Buffer info = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default()
                    .layout(pipelineLayout)
                    .stage(VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default()
                            .stage(VK12.VK_SHADER_STAGE_COMPUTE_BIT)
                            .module(shaderModule)
                            .pName(stack.UTF8("main")));
            StorageImage.check(VK12.vkCreateComputePipelines(device, 0L, info, null, handle),
                    "vkCreateComputePipelines");
            pipeline = handle.get(0);
        } finally {
            VK12.vkDestroyShaderModule(device, shaderModule, null);
        }
    }

    /** Records one dispatch covering {@code width x height} pixels. Call at most once per frame. */
    public void dispatch(VkCommandBuffer cmd, int width, int height, ByteBuffer pushConstants, Binding... bindings) {
        long set = sets[nextSet];
        nextSet = (nextSet + 1) % SET_RING;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(descriptorTypes.length, stack);
            for (int i = 0; i < descriptorTypes.length; i++) {
                Binding binding = bindings[i];
                VkWriteDescriptorSet write = writes.get(i).sType$Default()
                        .dstSet(set)
                        .dstBinding(i)
                        .descriptorCount(1)
                        .descriptorType(descriptorTypes[i]);
                if (binding.imageView() != 0L) {
                    write.pImageInfo(VkDescriptorImageInfo.calloc(1, stack)
                            .sampler(sampler)
                            .imageView(binding.imageView())
                            .imageLayout(VK12.VK_IMAGE_LAYOUT_GENERAL));
                } else {
                    write.pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack)
                            .buffer(binding.buffer())
                            .offset(binding.offset())
                            .range(binding.range()));
                }
            }
            VK12.vkUpdateDescriptorSets(device, writes, null);
            VK12.vkCmdBindPipeline(cmd, VK12.VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
            VK12.vkCmdBindDescriptorSets(cmd, VK12.VK_PIPELINE_BIND_POINT_COMPUTE, pipelineLayout, 0,
                    stack.longs(set), null);
            if (pushConstants != null) {
                VK12.vkCmdPushConstants(cmd, pipelineLayout, VK12.VK_SHADER_STAGE_COMPUTE_BIT, 0, pushConstants);
            }
            VK12.vkCmdDispatch(cmd, groups(width), groups(height), 1);
        }
    }

    private static int groups(int pixels) {
        return (pixels + WORKGROUP_SIZE - 1) / WORKGROUP_SIZE;
    }

    /** Makes all earlier GPU writes visible to everything recorded after this. */
    public static void fullBarrier(VkCommandBuffer cmd) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int access = VK12.VK_ACCESS_MEMORY_READ_BIT | VK12.VK_ACCESS_MEMORY_WRITE_BIT;
            VkMemoryBarrier.Buffer barrier = VkMemoryBarrier.calloc(1, stack).sType$Default()
                    .srcAccessMask(access)
                    .dstAccessMask(access);
            VK12.vkCmdPipelineBarrier(cmd, VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,
                    VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, barrier, null, null);
        }
    }

    /** Destroys the pass once the GPU no longer uses it. */
    public void release() {
        VulkanRuntime.releaseAfterUse(this::destroy);
    }

    private void destroy() {
        VK12.vkDestroyPipeline(device, pipeline, null);
        VK12.vkDestroyPipelineLayout(device, pipelineLayout, null);
        VK12.vkDestroyDescriptorPool(device, descriptorPool, null);
        VK12.vkDestroyDescriptorSetLayout(device, setLayout, null);
        VK12.vkDestroySampler(device, sampler, null);
    }
}
