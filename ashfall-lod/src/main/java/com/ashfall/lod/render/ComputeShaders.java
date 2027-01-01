package com.ashfall.lod.render;

import com.ashfall.lod.vk.ShaderCompiler;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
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
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shaders that share one list of inputs and outputs, and the memory to tell the graphics card about these. */
final class ComputeShaders implements AutoCloseable {

    /** Enough for everything of one frame. */
    private static final int SETS = 16;

    private final VulkanAccess access;
    private final VkDevice vk;
    private final ShaderCompiler compiler;
    private final int[] types;
    private final long setLayout;
    private final long layout;
    private final List<Long> pipelines = new ArrayList<>();
    private final ArrayDeque<Long> freePools = new ArrayDeque<>();
    private long pool;
    private boolean closed;

    /**
     * @param stages the kinds of shaders that read the inputs
     * @param types  the Vulkan descriptor type of each binding
     */
    ComputeShaders(VulkanAccess access, ShaderCompiler compiler, int stages, int[] types) {
        this.access = access;
        this.vk = access.vk();
        this.compiler = compiler;
        this.types = types;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(types.length, stack);
            for (int i = 0; i < types.length; i++) {
                bindings.get(i).binding(i).descriptorType(types[i]).descriptorCount(1).stageFlags(stages);
            }
            LongBuffer out = stack.mallocLong(1);
            VulkanAccess.check(VK12.vkCreateDescriptorSetLayout(vk, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(bindings), null, out));
            setLayout = out.get(0);
            VulkanAccess.check(VK12.vkCreatePipelineLayout(vk, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(setLayout)), null, out));
            layout = out.get(0);
        }
    }

    long load(String file, Map<String, String> macros) throws IOException {
        long pipeline = compile(file, macros);
        pipelines.add(pipeline);
        return pipeline;
    }

    private long compile(String file, Map<String, String> macros) throws IOException {
        long module = module(vk, compiler.compileCompute(file, macros));
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.mallocLong(1);
            VkComputePipelineCreateInfo.Buffer info = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(layout)
                    .stage(VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default().stage(VK12.VK_SHADER_STAGE_COMPUTE_BIT).module(module).pName(stack.UTF8("main")));
            VulkanAccess.check(VK12.vkCreateComputePipelines(vk, 0L, info, null, out));
            return out.get(0);
        } finally {
            VK12.vkDestroyShaderModule(vk, module, null);
        }
    }

    static long module(VkDevice vk, byte[] spirv) {
        ByteBuffer code = MemoryUtil.memAlloc(spirv.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            code.put(spirv).flip();
            LongBuffer out = stack.mallocLong(1);
            VulkanAccess.check(VK12.vkCreateShaderModule(vk, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code), null, out));
            return out.get(0);
        } finally {
            MemoryUtil.memFree(code);
        }
    }

    /** For pipelines that are made elsewhere. */
    long layout() {
        return layout;
    }

    /** Call once per frame, before the first {@link #inputs}. */
    void newFrame() {
        if (freePools.isEmpty()) {
            freePools.add(createPool());
        }
        long used = freePools.poll();
        pool = used;
        access.afterUse(() -> {
            if (closed) {
                VK12.vkDestroyDescriptorPool(vk, used, null);
            } else {
                VK12.vkResetDescriptorPool(vk, used, 0);
                freePools.add(used);
            }
        });
    }

    private long createPool() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(types.length, stack);
            for (int i = 0; i < types.length; i++) {
                sizes.get(i).type(types[i]).descriptorCount(SETS);
            }
            LongBuffer out = stack.mallocLong(1);
            VulkanAccess.check(VK12.vkCreateDescriptorPool(vk, VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(SETS).pPoolSizes(sizes), null, out));
            return out.get(0);
        }
    }

    /** What to bind: part of a buffer, or a picture. */
    record Input(long buffer, long offset, long size, long view, long sampler) {
        static Input of(GpuBufferSlice slice) {
            return new Input(((VulkanGpuBuffer) slice.buffer()).vkBuffer(), slice.offset(), slice.length(), 0, 0);
        }

        static Input picture(long view, long sampler) {
            return new Input(0, 0, 0, view, sampler);
        }
    }

    /** @param inputs one for each binding, {@code null} for those that no shader reads this time */
    long inputs(Input... inputs) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.mallocLong(1);
            VulkanAccess.check(VK12.vkAllocateDescriptorSets(vk, VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().descriptorPool(pool).pSetLayouts(stack.longs(setLayout)), out));
            long set = out.get(0);
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(types.length, stack);
            int count = 0;
            for (int i = 0; i < types.length; i++) {
                Input input = inputs[i];
                if (input == null) {
                    continue;
                }
                VkWriteDescriptorSet write = writes.get(count++).sType$Default().dstSet(set).dstBinding(i).descriptorCount(1).descriptorType(types[i]);
                if (input.view != 0) {
                    write.pImageInfo(VkDescriptorImageInfo.calloc(1, stack).imageView(input.view).sampler(input.sampler).imageLayout(VK12.VK_IMAGE_LAYOUT_GENERAL));
                } else {
                    write.pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack).buffer(input.buffer).offset(input.offset).range(input.size));
                }
            }
            writes.limit(count);
            VK12.vkUpdateDescriptorSets(vk, writes, null);
            return set;
        }
    }

    private void bind(VkCommandBuffer commands, long pipeline, long set) {
        VK12.vkCmdBindPipeline(commands, VK12.VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VK12.vkCmdBindDescriptorSets(commands, VK12.VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, stack.longs(set), null);
        }
    }

    void run(VkCommandBuffer commands, long pipeline, long set, int x, int y) {
        bind(commands, pipeline, set);
        VK12.vkCmdDispatch(commands, x, y, 1);
    }

    /** With the number of groups from a buffer. */
    void run(VkCommandBuffer commands, long pipeline, long set, VulkanGpuBuffer counts, long offset) {
        bind(commands, pipeline, set);
        VK12.vkCmdDispatchIndirect(commands, counts.vkBuffer(), offset);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        access.afterUse(() -> {
            freePools.forEach(free -> VK12.vkDestroyDescriptorPool(vk, free, null));
            pipelines.forEach(pipeline -> VK12.vkDestroyPipeline(vk, pipeline, null));
            VK12.vkDestroyPipelineLayout(vk, layout, null);
            VK12.vkDestroyDescriptorSetLayout(vk, setLayout, null);
        });
    }
}
