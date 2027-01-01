package com.ashfall.lod.mixin;

import com.ashfall.lod.render.LodClient;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the LOD about changed light. */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {

    @Shadow
    @Final
    private ClientLevel level;

    @Inject(method = "onLightUpdate", at = @At("HEAD"), require = 1)
    private void ashfall_lod$lightChanged(LightLayer layer, SectionPos pos, CallbackInfo ci) {
        LodClient.chunkChanged(level, pos.x(), pos.z());
    }
}
