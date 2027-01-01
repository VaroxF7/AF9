package com.ashfall.lod.render;

import com.ashfall.lod.vk.ShaderCompiler;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.EXTMeshShader;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import org.lwjgl.vulkan.VkPipelineColorBlendStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDepthStencilStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDynamicStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineMultisampleStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRasterizationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo;

import java.io.IOException;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws the faces that {@link GpuCulling} found with mesh shaders. These read each face once, where a vertex shader reads it for
 * every corner.
 *
 * <p>The game has no mesh shaders, so these pipelines are made here. They look exactly like those of {@link LodPipelines}, share
 * the source of their shaders, and are used within the game's own render pass.
 */
final class MeshDraws implements AutoCloseable {

    interface Includes {
        String read(String namespace, String path) throws IOException;
    }

    /** Everything the shaders read has a fixed place, by the name of its block or sampler. */
    private static final List<String> BINDINGS = List.of("Projection", "Fog", "Globals", "LodFrame",
            "LodQuads", "LodCorners", "LodFaces", "LodBiomes", "LodVisible", "LodSections", "LodDraws", "LodMask",
            "LodAtlas", "Sampler2", "SkySampler");
    private static final int UNIFORMS = 4;
    private static final int BUFFERS = 8;

    private static final Pattern INCLUDE = Pattern.compile("(?m)^#include <(\\w+):([\\w./]+)>$");
    private static final Pattern BLOCK = Pattern.compile("layout\\((std140|std430)\\)( uniform | readonly buffer )(\\w+)");
    private static final Pattern SAMPLER = Pattern.compile("(?m)^uniform sampler2D (\\w+);");

    private final VulkanAccess access;
    private final ComputeShaders inputs;
    private final Map<String, Long> pipelines = new HashMap<>();
    private @Nullable RenderPassLayout layout;
    private long set;

    private MeshDraws(VulkanAccess access) {
        this.access = access;
        int[] types = new int[BINDINGS.size()];
        for (int i = 0; i < types.length; i++) {
            types[i] = i < UNIFORMS ? VK12.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER : i < UNIFORMS + BUFFERS ? VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER
                    : VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
        }
        this.inputs = new ComputeShaders(access, null, EXTMeshShader.VK_SHADER_STAGE_MESH_BIT_EXT | VK12.VK_SHADER_STAGE_FRAGMENT_BIT, types);
    }

    /** @return {@code null} if the graphics card has no mesh shaders */
    static @Nullable MeshDraws create(VulkanAccess access) {
        return access.vk().getCapabilities().VK_EXT_mesh_shader ? new MeshDraws(access) : null;
    }

    void newFrame() {
        inputs.newFrame();
    }

    /**
     * Call before the draws, with everything else already given to the pass by name.
     *
     * @return whether the pass has all that is needed
     */
    boolean prepare(RenderPass pass) {
        Map<String, Object> known = access.uniforms(pass);
        ComputeShaders.Input[] all = new ComputeShaders.Input[BINDINGS.size()];
        for (int i = 0; i < all.length; i++) {
            String name = BINDINGS.get(i);
            Object value = known.get(name);
            if (value instanceof GpuBufferSlice buffer) {
                all[i] = ComputeShaders.Input.of(buffer);
            } else if (value instanceof TextureViewAndSampler picture) {
                all[i] = ComputeShaders.Input.picture(((VulkanGpuTextureView) picture.view()).vkImageView(), ((VulkanGpuSampler) picture.sampler()).vkSampler());
            } else if (!name.equals("SkySampler")) {
                return false;
            }
        }
        set = inputs.inputs(all);
        return true;
    }

    /** @param list the number of the list in {@link GpuCulling} */
    void draw(RenderPass pass, GpuCulling culling, int list, LodPipelines.Kind kind, boolean masked, boolean improvedFog) {
        RenderPassLayout.Subpass subpass = pass.activeSubpass();
        if (!subpass.renderPassLayout().equals(layout)) {
            dropPipelines();
            layout = subpass.renderPassLayout();
        }
        long pipeline = pipelines.computeIfAbsent(list + "/" + improvedFog , key -> {
            try {
                return create(list, kind, masked, improvedFog, subpass);
            } catch (IOException e) {
                throw new IllegalStateException("The mesh shaders cannot be read", e);
            }
        });
        VkCommandBuffer commands = access.commands();
        VK12.vkCmdBindPipeline(commands, VK12.VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VK12.vkCmdBindDescriptorSets(commands, VK12.VK_PIPELINE_BIND_POINT_GRAPHICS, inputs.layout(), 0, stack.longs(set), null);
        }
        EXTMeshShader.vkCmdDrawMeshTasksIndirectEXT(commands, culling.draws().vkBuffer(), GpuCulling.meshDraw(list), 1, 0);
    }

    private static String readResource(String namespace, String path) throws IOException {
        Identifier id = Identifier.fromNamespaceAndPath(namespace, "shaders/" + path);
        try (var in = Minecraft.getInstance().getResourceManager().open(id)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Turns a shader that is written for the game's own renderer into one with fixed places for everything. */
    static String translate(String source, Includes includes, List<String> defines) throws IOException {
        for (Matcher include = INCLUDE.matcher(source); include.find(); include = INCLUDE.matcher(source)) {
            source = include.replaceFirst(Matcher.quoteReplacement(includes.read(include.group(1), "include/" + include.group(2))));
        }
        source = BLOCK.matcher(source).replaceAll(found -> "layout(" + found.group(1) + ", binding = " + binding(found.group(3)) + ")" + found.group(2) + found.group(3));
        source = SAMPLER.matcher(source).replaceAll(found -> "layout(binding = " + binding(found.group(1)) + ") uniform sampler2D " + found.group(1) + ";");
        StringBuilder head = new StringBuilder("#version 460\n#extension GL_EXT_mesh_shader : require\n#define MESH_SHADER\n");
        defines.forEach(define -> head.append("#define ").append(define).append('\n'));
        return head + source.replaceFirst("#version \\d+\\n", "");
    }

    private static int binding(String name) {
        int at = BINDINGS.indexOf(name);
        if (at < 0) {
            throw new IllegalArgumentException("No place for " + name);
        }
        return at;
    }

    static List<String> defines(int list, LodPipelines.Kind kind, boolean masked, boolean improvedFog) {
        List<String> defines = new ArrayList<>(List.of("LIST " + list));
        if (masked) {
            defines.add("VANILLA_MASK");
        }
        if (kind != LodPipelines.Kind.OPAQUE) {
            defines.add("SEE_THROUGH");
        }
        if (kind == LodPipelines.Kind.CUTOUT) {
            defines.add("ALPHA_CUTOUT 0.5");
        }
        if (improvedFog) {
            defines.add("IMPROVED_FOG");
        }
        return defines;
    }

    private long create(int list, LodPipelines.Kind kind, boolean masked, boolean improvedFog, RenderPassLayout.Subpass subpass) throws IOException {
        List<String> defines = defines(list, kind, masked, improvedFog);
        long mesh;
        long fragment;
        try (ShaderCompiler compiler = new ShaderCompiler()) {
            mesh = ComputeShaders.module(access.vk(), compiler.compileTerrain("lod_terrain.msh",
                    translate(readResource("ashfall_lod", "core/lod_terrain.msh"), MeshDraws::readResource, defines), true));
            fragment = ComputeShaders.module(access.vk(), compiler.compileTerrain("lod_terrain.fsh",
                    translate(readResource("ashfall_lod", "core/lod_terrain.fsh"), MeshDraws::readResource, defines), false));
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPipelineShaderStageCreateInfo.Buffer stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);
            stages.get(0).sType$Default().stage(EXTMeshShader.VK_SHADER_STAGE_MESH_BIT_EXT).module(mesh).pName(stack.UTF8("main"));
            stages.get(1).sType$Default().stage(VK12.VK_SHADER_STAGE_FRAGMENT_BIT).module(fragment).pName(stack.UTF8("main"));
            ColorTargetState color = LodPipelines.color(kind);
            VkPipelineColorBlendAttachmentState.Buffer blend = VkPipelineColorBlendAttachmentState.calloc(1, stack).colorWriteMask(VulkanConst.toVk(color));
            if (color.blendFunction().isPresent()) {
                BlendFunction how = color.blendFunction().get();
                blend.blendEnable(true).colorBlendOp(VulkanConst.toVk(how.color().op())).alphaBlendOp(VulkanConst.toVk(how.alpha().op()))
                        .srcColorBlendFactor(VulkanConst.toVk(how.color().sourceFactor())).dstColorBlendFactor(VulkanConst.toVk(how.color().destFactor()))
                        .srcAlphaBlendFactor(VulkanConst.toVk(how.alpha().sourceFactor())).dstAlphaBlendFactor(VulkanConst.toVk(how.alpha().destFactor()));
            }
            DepthStencilState depth = DepthStencilState.DEFAULT;
            VkGraphicsPipelineCreateInfo.Buffer info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default().pStages(stages)
                    .pRasterizationState(VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default().polygonMode(VK12.VK_POLYGON_MODE_FILL)
                            .cullMode(kind.culls(masked) ? VK12.VK_CULL_MODE_BACK_BIT : VK12.VK_CULL_MODE_NONE)
                            .frontFace(VK12.VK_FRONT_FACE_CLOCKWISE).lineWidth(1f))
                    .pDepthStencilState(VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default().depthTestEnable(true)
                            .depthWriteEnable(depth.writeDepth()).depthCompareOp(VulkanConst.toVk(depth.depthTest())))
                    .pColorBlendState(VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default().pAttachments(blend))
                    .pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
                    .pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(VK12.VK_SAMPLE_COUNT_1_BIT))
                    .pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
                            .pDynamicStates(stack.ints(VK12.VK_DYNAMIC_STATE_VIEWPORT, VK12.VK_DYNAMIC_STATE_SCISSOR)))
                    .layout(inputs.layout()).renderPass(access.device().renderpassCache().getRenderPass(subpass.renderPassLayout())).subpass(subpass.index());
            LongBuffer out = stack.mallocLong(1);
            VulkanAccess.check(VK12.vkCreateGraphicsPipelines(access.vk(), 0L, info, null, out));
            return out.get(0);
        } finally {
            VK12.vkDestroyShaderModule(access.vk(), mesh, null);
            VK12.vkDestroyShaderModule(access.vk(), fragment, null);
        }
    }

    private void dropPipelines() {
        List<Long> old = new ArrayList<>(pipelines.values());
        pipelines.clear();
        if (!old.isEmpty()) {
            access.afterUse(() -> old.forEach(pipeline -> VK12.vkDestroyPipeline(access.vk(), pipeline, null)));
        }
    }

    @Override
    public void close() {
        dropPipelines();
        inputs.close();
    }
}
