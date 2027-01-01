package com.ashfall.lod.mixin;

import com.ashfall.lod.seedgen.SeedThread;
import net.minecraft.TracingExecutor;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps generator work that SeedGen started on SeedGen's own threads instead of the game's worker pool. */
@Mixin(Util.class)
public abstract class UtilMixin {

    @Inject(method = "backgroundExecutor", at = @At("HEAD"), cancellable = true)
    private static void ashfallLod$staySeedThread(CallbackInfoReturnable<TracingExecutor> cir) {
        if (Thread.currentThread() instanceof SeedThread thread && thread.keepsWork()) {
            cir.setReturnValue(SeedThread.DIRECT);
        }
    }
}
