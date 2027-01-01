package com.ashfall.upscale.mixin;

import com.ashfall.upscale.dlss.StreamlineFeatureSet;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Set;

/** Offers DLSS's Vulkan needs as an optional feature set; Blaze3D enables it only where all of it is supported. */
@Mixin(VulkanFeatureSets.class)
public abstract class StreamlineFeatureSetsMixin {

    @ModifyReturnValue(method = "optionalFeatureSets", at = @At("RETURN"))
    private static Set<FeatureSet> ashfallUpscale$offerDlss(Set<FeatureSet> original) {
        return StreamlineFeatureSet.addTo(original);
    }
}
