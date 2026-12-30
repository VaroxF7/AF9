package com.ashfall.lod.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * Narrow Mixin on Minecraft 26.4.1 RenderPearl's {@link VulkanFeatureSets#optionalFeatureSets()}
 * requesting Ashfall LOD's optional Vulkan 1.2+ device extensions at startup ONLY when advertised
 * by the physical GPU ({@code VK_EXT_mesh_shader}, {@code VK_EXT_subgroup_size_control} for Wave32,
 * {@code VK_KHR_dynamic_rendering}, {@code VK_EXT_descriptor_indexing},
 * {@code VK_KHR_buffer_device_address}, {@code VK_EXT_sampler_filter_minmax},
 * {@code VK_KHR_draw_indirect_count}).
 */
@Mixin(VulkanFeatureSets.class)
public abstract class VulkanFeatureSetsMixin {

    @Inject(method = "optionalFeatureSets", at = @At("RETURN"), cancellable = true, require = 0)
    private static void ashfallLod$appendOptionalVulkanExtensions(CallbackInfoReturnable<Set<FeatureSet>> cir) {
        Set<FeatureSet> merged = new ObjectOpenHashSet<>(cir.getReturnValue());
        merged.add(new FeatureSet("Ashfall LOD Mesh Shader", Set.of("VK_EXT_mesh_shader"), Set.of()));
        merged.add(new FeatureSet("Ashfall LOD Subgroup Size Control (Wave32)", Set.of("VK_EXT_subgroup_size_control"), Set.of()));
        merged.add(new FeatureSet("Ashfall LOD Dynamic Rendering", Set.of("VK_KHR_dynamic_rendering"), Set.of()));
        merged.add(new FeatureSet("Ashfall LOD Descriptor Indexing", Set.of("VK_EXT_descriptor_indexing"), Set.of()));
        merged.add(new FeatureSet("Ashfall LOD Buffer Device Address", Set.of("VK_KHR_buffer_device_address"), Set.of()));
        merged.add(new FeatureSet("Ashfall LOD MinMax Hi-Z Sampler", Set.of("VK_EXT_sampler_filter_minmax"), Set.of()));
        merged.add(new FeatureSet("Ashfall LOD Draw Indirect Count", Set.of("VK_KHR_draw_indirect_count"), Set.of()));
        cir.setReturnValue(merged);
    }
}
