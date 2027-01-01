package com.ashfall.core.mixin.world;

import com.ashfall.core.snow.SnowUnderTrees;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Snowfall under trees ({@link SnowUnderTrees}), for the chunks the server ticks anyway. The mod it comes from went through every loaded chunk a second time
 * in each tick to find the same ones.
 */
@Mixin(ServerLevel.class)
public abstract class SnowUnderTreesTickMixin {

    @Inject(method = "tickChunk", at = @At("HEAD"))
    private void ashfall$snowUnderTrees(LevelChunk chunk, int randomTickSpeed, CallbackInfo ci) {
        SnowUnderTrees.tickChunk((ServerLevel) (Object) this, chunk);
    }
}
