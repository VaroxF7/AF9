package com.ashfall.upscale.pipeline;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import org.lwjgl.system.Struct;
import org.lwjgl.vulkan.VkPhysicalDeviceCoherentMemoryFeaturesAMD;
import org.lwjgl.vulkan.VkPhysicalDeviceComputeShaderDerivativesFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceCooperativeMatrixFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceMaintenance4Features;
import org.lwjgl.vulkan.VkPhysicalDeviceShaderDemoteToHelperInvocationFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceShaderFloat8FeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceShaderIntegerDotProductFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceSubgroupSizeControlFeatures;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * GPU features for the upscalers, taken from the device setup of AMD's own Vulkan sample. FSR checks what the
 * GPU supports, not what the game switched on, so everything it may use has to be enabled here.
 *
 * <p>The game enables an optional set only if the GPU supports all of it. Each feature is therefore its own
 * set: a missing one never takes another one down.
 */
public final class UpscalerFeatureSets {

    private UpscalerFeatureSets() {
    }

    public static List<FeatureSet> optional() {
        List<FeatureSet> sets = new ArrayList<>();
        core(sets, VulkanFeatureSets.VK10_FEATURES_STRUCT,
                "shaderStorageImageExtendedFormats",
                "shaderStorageImageReadWithoutFormat",
                "shaderStorageImageWriteWithoutFormat",
                "shaderImageGatherExtended",
                "shaderInt16",
                "shaderInt64");
        core(sets, VulkanFeatureSets.VK11_FEATURES_STRUCT,
                "storageBuffer16BitAccess",
                "uniformAndStorageBuffer16BitAccess");
        core(sets, VulkanFeatureSets.VK12_FEATURES_STRUCT,
                "shaderFloat16",
                "shaderInt8",
                "storageBuffer8BitAccess",
                "uniformAndStorageBuffer8BitAccess",
                "descriptorIndexing",
                "descriptorBindingPartiallyBound",
                "runtimeDescriptorArray",
                "shaderSampledImageArrayNonUniformIndexing",
                "shaderStorageImageArrayNonUniformIndexing",
                "shaderStorageBufferArrayNonUniformIndexing",
                "shaderUniformBufferArrayNonUniformIndexing",
                "scalarBlockLayout",
                "uniformBufferStandardLayout",
                "shaderSubgroupExtendedTypes",
                "subgroupBroadcastDynamicId",
                "vulkanMemoryModel",
                "vulkanMemoryModelDeviceScope",
                "bufferDeviceAddress");

        // The machine learning part of FSR 4
        extension(sets, "VK_KHR_cooperative_matrix", VkPhysicalDeviceCooperativeMatrixFeaturesKHR.class,
                "cooperativeMatrix");
        extension(sets, "VK_EXT_shader_float8", VkPhysicalDeviceShaderFloat8FeaturesEXT.class,
                "shaderFloat8", "shaderFloat8CooperativeMatrix");
        extension(sets, "VK_KHR_shader_integer_dot_product", VkPhysicalDeviceShaderIntegerDotProductFeatures.class,
                "shaderIntegerDotProduct");

        extension(sets, "VK_EXT_subgroup_size_control", VkPhysicalDeviceSubgroupSizeControlFeatures.class,
                "subgroupSizeControl", "computeFullSubgroups");
        extension(sets, "VK_KHR_compute_shader_derivatives", VkPhysicalDeviceComputeShaderDerivativesFeaturesKHR.class,
                "computeDerivativeGroupLinear");
        extension(sets, "VK_EXT_shader_demote_to_helper_invocation",
                VkPhysicalDeviceShaderDemoteToHelperInvocationFeatures.class, "shaderDemoteToHelperInvocation");
        extension(sets, "VK_KHR_maintenance4", VkPhysicalDeviceMaintenance4Features.class, "maintenance4");
        extension(sets, "VK_AMD_device_coherent_memory", VkPhysicalDeviceCoherentMemoryFeaturesAMD.class,
                "deviceCoherentMemory");
        return sets;
    }

    private static void core(List<FeatureSet> sets, VulkanPNextStruct struct, String... features) {
        for (String feature : features) {
            sets.add(new FeatureSet("Ashfall Upscale " + feature, Set.of(), Set.of(new VulkanFeature(struct, feature))));
        }
    }

    private static <T extends Struct<?>> void extension(List<FeatureSet> sets, String extension, Class<T> structClass,
                                                        String... features) {
        VulkanPNextStruct struct = new VulkanPNextStruct(structClass);
        sets.add(new FeatureSet("Ashfall Upscale " + extension, Set.of(extension),
                Arrays.stream(features).map(f -> new VulkanFeature(struct, f)).collect(Collectors.toSet())));
    }
}
