package com.ashfall.lod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkFramebufferCreateInfo;
import org.lwjgl.vulkan.VkMemoryBarrier;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkRenderPassBeginInfo;
import org.lwjgl.vulkan.VkSubpassBeginInfo;
import org.lwjgl.vulkan.VkSubpassEndInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.LongBuffer;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The way to the parts of the game's Vulkan renderer that its own interface does not offer: the command buffer of the current
 * frame, and leaving a render pass for a moment.
 *
 * <p>Works through reflection, so another version of the game or of Iris in the worst case means that the LOD is drawn the
 * simple way.
 */
final class VulkanAccess {

    /** An open render pass that other work can be put into the middle of. */
    interface OpenPass {
        /** @return the depth this pass draws to */
        GpuTextureView depth();

        void leave(VkCommandBuffer commands);

        /** Goes on where the pass was left, with everything that was drawn so far. */
        void enter(VkCommandBuffer commands);
    }

    private final VulkanDevice device;
    private final VulkanCommandEncoder encoder;
    private final Method commandBuffer;

    private VulkanAccess(VulkanDevice device) throws ReflectiveOperationException {
        this.device = device;
        this.encoder = device.createCommandEncoder();
        this.commandBuffer = method(VulkanCommandEncoder.class, "commandBuffer");
    }

    /** @return {@code null} if the game draws with OpenGL */
    static @Nullable VulkanAccess find() throws ReflectiveOperationException {
        Object front = RenderSystem.getDevice();
        return read(front, "backend") instanceof VulkanDevice device ? new VulkanAccess(device) : null;
    }

    VulkanDevice device() {
        return device;
    }

    VkDevice vk() {
        return device.vkDevice();
    }

    /** @return the commands of the current frame. Valid until the game does something else */
    VkCommandBuffer commands() {
        try {
            return (VkCommandBuffer) commandBuffer.invoke(encoder);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The game's command buffer cannot be reached", e);
        }
    }

    /** @return the largest part of a buffer that a shader can read */
    long mostBufferBytes() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
            VK12.vkGetPhysicalDeviceProperties(vk().getPhysicalDevice(), properties);
            return Integer.toUnsignedLong(properties.limits().maxStorageBufferRange());
        }
    }

    /** Runs something once the graphics card is done with everything recorded so far. */
    void afterUse(Runnable action) {
        encoder.queueForDestroy(action::run);
    }

    /** @return the pass if it can be left, {@code null} if it is of an unknown kind */
    @Nullable OpenPass open(RenderPass pass) {
        try {
            Object backend = read(pass, "backend");
            if (backend.getClass() == VulkanRenderPass.class) {
                return ofGame(pass);
            }
            return backend.getClass().getName().equals("net.irisshaders.iris.pipeline.WorldRenderPass") ? ofIris(backend) : null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The render pass cannot be left", e);
        }
    }

    @SuppressWarnings("unchecked")
    private @Nullable OpenPass ofGame(RenderPass pass) throws ReflectiveOperationException {
        RenderPassLayout layout = pass.layout();
        List<GpuTextureView> views = (List<GpuTextureView>) read(pass, "attachmentTextureViews");
        RenderPass.RenderArea area = (RenderPass.RenderArea) read(pass, "renderArea");
        int depth = layout.subpasses().size() == 1 ? layout.subpass(0).depthStencilAttachment() : -1;
        if (depth < 0) {
            return null;
        }
        List<RenderPassDescriptor.Attachment> kept = views.stream().map(view -> new RenderPassDescriptor.Attachment(view, true, true, null)).toList();
        return new OpenPass() {
            @Override
            public GpuTextureView depth() {
                return views.get(depth);
            }

            @Override
            public void leave(VkCommandBuffer commands) {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    VK12.vkCmdEndRenderPass2(commands, VkSubpassEndInfo.calloc(stack).sType$Default());
                }
            }

            @Override
            public void enter(VkCommandBuffer commands) {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    long renderPass = device.renderpassCache().getRenderPass(layout, kept);
                    LongBuffer images = stack.mallocLong(views.size());
                    for (int i = 0; i < views.size(); i++) {
                        images.put(i, ((VulkanGpuTextureView) views.get(i)).vkImageView());
                    }
                    LongBuffer framebuffer = stack.mallocLong(1);
                    check(VK12.vkCreateFramebuffer(vk(), VkFramebufferCreateInfo.calloc(stack).sType$Default().renderPass(renderPass)
                            .pAttachments(images).width(views.getFirst().getWidth(0)).height(views.getFirst().getHeight(0)).layers(1), null, framebuffer));
                    long made = framebuffer.get(0);
                    afterUse(() -> VK12.vkDestroyFramebuffer(vk(), made, null));
                    VkRenderPassBeginInfo begin = VkRenderPassBeginInfo.calloc(stack).sType$Default().renderPass(renderPass).framebuffer(made);
                    begin.renderArea().offset().set(area.x(), area.y());
                    begin.renderArea().extent().set(area.width(), area.height());
                    VK12.vkCmdBeginRenderPass2(commands, begin, VkSubpassBeginInfo.calloc(stack).sType$Default().contents(VK12.VK_SUBPASS_CONTENTS_INLINE));
                }
            }
        };
    }

    /** Iris draws the world into the textures of the shader pack, with render passes of its own. */
    private static @Nullable OpenPass ofIris(Object worldPass) throws ReflectiveOperationException {
        Object commandsOfIris = read(worldPass, "commands");
        RenderPassDescriptor descriptor = (RenderPassDescriptor) read(commandsOfIris, "descriptor");
        int depth = descriptor.layout().subpasses().size() == 1 ? descriptor.layout().subpass(0).depthStencilAttachment() : -1;
        if (depth < 0) {
            return null;
        }
        ClassLoader loader = worldPass.getClass().getClassLoader();
        Object backend = Class.forName("net.irisshaders.iris.Iris", true, loader).getMethod("getRenderBackend").invoke(null);
        Object passes = backend.getClass().getMethod("getRenderPassCache").invoke(backend);
        Method begin = passes.getClass().getMethod("begin", VkCommandBuffer.class, MemoryStack.class, RenderPassDescriptor.class);
        return new OpenPass() {
            @Override
            public GpuTextureView depth() {
                return descriptor.attachments().get(depth).textureView();
            }

            @Override
            public void leave(VkCommandBuffer commands) {
                VK12.vkCmdEndRenderPass(commands);
            }

            @Override
            public void enter(VkCommandBuffer commands) {
                // What the pass cleared at its start must not be cleared again.
                Supplier<String> label = descriptor.label();
                RenderPassDescriptor again = new RenderPassDescriptor(label, descriptor.layout(), descriptor.attachments().stream()
                        .map(old -> new RenderPassDescriptor.Attachment(old.textureView(), true, true, null)).toList(), descriptor.renderArea());
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    begin.invoke(passes, commands, stack, again);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("The render pass of Iris cannot be continued", e);
                }
            }
        };
    }

    /** @return everything that was given to a pass of the game by name */
    @SuppressWarnings("unchecked")
    Map<String, Object> uniforms(RenderPass pass) {
        try {
            return (Map<String, Object>) read(pass, "uniforms");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The render pass cannot be read", e);
        }
    }

    /** Everything recorded before is finished and visible to everything recorded after. */
    static void barrier(VkCommandBuffer commands) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int all = VK12.VK_ACCESS_MEMORY_READ_BIT | VK12.VK_ACCESS_MEMORY_WRITE_BIT;
            VK12.vkCmdPipelineBarrier(commands, VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0,
                    VkMemoryBarrier.calloc(1, stack).sType$Default().srcAccessMask(all).dstAccessMask(all), null, null);
        }
    }

    static void check(int result) {
        if (result != VK12.VK_SUCCESS) {
            throw new IllegalStateException("Vulkan error " + result);
        }
    }

    private static Object read(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException e) {
                // Maybe further up.
            }
        }
        throw new NoSuchFieldException(owner.getClass().getName() + "." + name);
    }

    private static Method method(Class<?> owner, String name) throws ReflectiveOperationException {
        Method method = owner.getDeclaredMethod(name);
        method.setAccessible(true);
        return method;
    }
}
