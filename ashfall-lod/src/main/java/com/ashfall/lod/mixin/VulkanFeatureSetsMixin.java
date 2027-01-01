package com.ashfall.lod.mixin;

import com.ashfall.lod.render.MeshShaderFeature;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

/** Asks for mesh shaders when the game creates its Vulkan device. Graphics cards without them are not affected. */
@Mixin(VulkanFeatureSets.class)
public abstract class VulkanFeatureSetsMixin {

    @Inject(method = "optionalFeatureSets", at = @At("RETURN"), cancellable = true)
    private static void ashfallLod$addMeshShaders(CallbackInfoReturnable<Set<FeatureSet>> cir) {
        Set<FeatureSet> merged = new HashSet<>(cir.getReturnValue());
        merged.add(MeshShaderFeature.set());
        cir.setReturnValue(merged);
    }
}
