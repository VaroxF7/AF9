package com.ashfall.lod.render;

import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import org.lwjgl.vulkan.VkPhysicalDeviceMeshShaderFeaturesEXT;

import java.util.Set;

/** What {@link MeshDraws} needs from the graphics card. The game only switches it on if all of it is there. */
public final class MeshShaderFeature {

    private MeshShaderFeature() {}

    public static FeatureSet set() {
        return new FeatureSet("Ashfall LOD mesh shaders", Set.of("VK_EXT_mesh_shader"),
                Set.of(new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceMeshShaderFeaturesEXT.class), "meshShader")));
    }
}
