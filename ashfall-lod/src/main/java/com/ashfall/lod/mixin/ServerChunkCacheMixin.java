package com.ashfall.lod.mixin;

import com.ashfall.lod.seedgen.SeedThread;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Some mods' features ask the level itself for a chunk instead of the region they are given; Dynamic Trees does for the climate. Every other thread then waits for
 * the server's next free moment. SeedGen's threads get the chunk they are building, and never make the server load one.
 */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"),
            cancellable = true, require = 1)
    private void ashfallLod$chunkInWork(int x, int z, ChunkStatus status, boolean load, CallbackInfoReturnable<ChunkAccess> cir) {
        if (Thread.currentThread() instanceof SeedThread thread) {
            cir.setReturnValue(thread.chunkFor(level, x, z, status, load));
        }
    }
}
