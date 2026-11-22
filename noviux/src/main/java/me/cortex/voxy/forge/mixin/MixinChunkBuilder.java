package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.thread.SodiumChunkThreadCoordinator;
import me.cortex.voxy.common.thread.SodiumQueueWaiter;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.util.List;

/**
 * Registers Embeddium's {@link ChunkBuilder} worker pool with {@link SodiumChunkThreadCoordinator}
 * once worker threads have started and unregisters cleanly upon shutdown.
 */
@Pseudo
@Mixin(value = ChunkBuilder.class, remap = false)
public abstract class MixinChunkBuilder {
    @Shadow @Final private List<Thread> threads;

    @Unique
    private static final Field VOXY_QUEUE_FIELD = findQueueField();

    @Unique
    private SodiumQueueWaiter voxy$queueWaiter;

    @Unique
    private static Field findQueueField() {
        try {
            Field f = ChunkBuilder.class.getDeclaredField("queue");
            f.setAccessible(true);
            return f;
        } catch (Throwable t) {
            Logger.warn("Unable to inspect ChunkBuilder.queue for Voxy thread sharing: " + t.getMessage());
            return null;
        }
    }

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void voxy$onBuilderInit(CallbackInfo ci) {
        if (VOXY_QUEUE_FIELD == null) {
            return;
        }
        try {
            Object queueObj = VOXY_QUEUE_FIELD.get(this);
            if (queueObj instanceof SodiumQueueWaiter.Holder holder) {
                this.voxy$queueWaiter = holder.voxy$getWaiter();
                SodiumChunkThreadCoordinator.onBuilderCreated(this.voxy$queueWaiter, this.threads.size());
            }
        } catch (Throwable t) {
            Logger.error("Failed to attach Voxy thread pool to Embeddium ChunkBuilder", t);
        }
    }

    @Inject(method = "shutdown", at = @At("RETURN"), remap = false)
    private void voxy$onBuilderShutdown(CallbackInfo ci) {
        if (this.voxy$queueWaiter != null) {
            SodiumChunkThreadCoordinator.onBuilderShutdown(this.voxy$queueWaiter);
            this.voxy$queueWaiter = null;
        }
    }
}
