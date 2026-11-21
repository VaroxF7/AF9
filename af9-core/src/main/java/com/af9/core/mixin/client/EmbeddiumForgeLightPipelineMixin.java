package com.af9.core.mixin.client;

import com.af9.core.client.light.NeighbourLightCache;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraftforge.client.model.lighting.QuadLighter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Embeddium resets every light pipeline when a chunk build starts (BlockRenderCache.init, after the world slice holds the new section): that
 * is where the neighbourhood cache of its Forge lighter starts a new generation (see {@link NeighbourLightCache}).
 */
@Pseudo
@Mixin(targets = "org.embeddedt.embeddium.render.chunk.light.ForgeLightPipeline", remap = false)
public abstract class EmbeddiumForgeLightPipelineMixin {
    @Shadow @Final private QuadLighter forgeLighter;
    @Shadow @Final private BlockAndTintGetter level;

    @Inject(method = "reset", at = @At("TAIL"), require = 0, remap = false)
    private void af9$newBuild(CallbackInfo ci) {
        if (this.forgeLighter instanceof NeighbourLightCache.Holder holder) {
            holder.af9$beginBuild(this.level);
        }
    }
}
