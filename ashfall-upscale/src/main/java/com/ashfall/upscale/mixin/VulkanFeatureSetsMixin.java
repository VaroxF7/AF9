package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.UpscalerFeatureSets;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

/** Asks for the GPU features FSR needs when the game creates its Vulkan device. */
@Mixin(VulkanFeatureSets.class)
public abstract class VulkanFeatureSetsMixin {

    @Inject(method = "optionalFeatureSets", at = @At("RETURN"), cancellable = true, require = 1)
    private static void ashfallUpscale$addUpscalerFeatures(CallbackInfoReturnable<Set<FeatureSet>> cir) {
        Set<FeatureSet> merged = new HashSet<>(cir.getReturnValue());
        merged.addAll(UpscalerFeatureSets.optional());
        cir.setReturnValue(merged);
    }
}
