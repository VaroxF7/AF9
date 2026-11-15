package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.forge.VisibleSections;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.lists.VisibleChunkCollector;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VisibleChunkCollector.class, remap = false)
public class MixinVisibleChunkCollector {
    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void voxy$begin(int frame, CallbackInfo ci) {
        //the shader pack shadow pass runs its own chunk collection (sun camera): it must not replace the set of sections visible to the player
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive()) return;
        VisibleSections.beginCollection();
    }

    @Inject(method = "visit", at = @At("HEAD"), remap = false)
    private void voxy$visit(RenderSection section, boolean visible, CallbackInfo ci) {
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive()) return;
        if (visible && section.isBuilt() && section.getFlags() != 0) {
            VisibleSections.add(SectionPos.asLong(section.getChunkX(), section.getChunkY(), section.getChunkZ()), section.containsTranslucentGeometry());
        }
    }
}
