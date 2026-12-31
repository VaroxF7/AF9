package com.ashfall.lod.mixin;

import com.ashfall.lod.seedgen.SeedThread;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** World generation of some mods asks for the running server. On SeedGen's threads that is the one whose land is built; nobody else ever sees it. */
@Mixin(ServerLifecycleHooks.class)
public abstract class ServerLifecycleHooksMixin {

    @Inject(method = "getCurrentServer", at = @At("HEAD"), cancellable = true, require = 1)
    private static void ashfallLod$serverInWork(CallbackInfoReturnable<MinecraftServer> cir) {
        if (Thread.currentThread() instanceof SeedThread thread && thread.server() != null) {
            cir.setReturnValue(thread.server());
        }
    }
}
