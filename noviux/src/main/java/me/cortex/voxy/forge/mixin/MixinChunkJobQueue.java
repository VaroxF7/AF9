package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.common.thread.SodiumQueueWaiter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Integrates Embeddium's {@code ChunkJobQueue} with Voxy's priority thread pool via {@link SodiumQueueWaiter}.
 * Local Embeddium chunk mesh jobs always take strict priority; idle builder threads help drain Voxy tasks.
 */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobQueue", remap = false)
public abstract class MixinChunkJobQueue implements SodiumQueueWaiter.Holder {
    @Shadow @Final private Semaphore semaphore;
    @Shadow @Final private AtomicBoolean isRunning;

    @Unique
    private SodiumQueueWaiter voxy$waiter;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void voxy$initWaiter(CallbackInfo ci) {
        this.voxy$waiter = new SodiumQueueWaiter(this.semaphore, this.isRunning::get);
    }

    @Override
    public SodiumQueueWaiter voxy$getWaiter() {
        return this.voxy$waiter;
    }

    @Redirect(
            method = "add",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/Semaphore;release(I)V"),
            remap = false
    )
    private void voxy$onAddRelease(Semaphore sem, int permits) {
        this.voxy$waiter.releaseLocal(permits);
    }

    @Redirect(
            method = "waitForNextJob",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/Semaphore;acquire()V"),
            remap = false
    )
    private void voxy$onWaitAcquire(Semaphore sem) throws InterruptedException {
        this.voxy$waiter.acquireLocalOrHelpVoxy();
    }

    @Redirect(
            method = "stealJob",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/Semaphore;release(I)V"),
            remap = false
    )
    private void voxy$onStealRollbackRelease(Semaphore sem, int permits) {
        this.voxy$waiter.releaseLocal(permits);
    }

    @Redirect(
            method = "shutdown",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/Semaphore;release(I)V"),
            remap = false
    )
    private void voxy$onShutdownRelease(Semaphore sem, int permits) {
        this.voxy$waiter.shutdown(permits);
    }
}
