package com.ashfall.core.mixin.ae2;

import appeng.api.networking.pathing.ChannelMode;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AE2 has no channels in Ashfall: every cable carries as many as the network needs ({@link ChannelMode#INFINITE}, AE2's own mode),
 * whatever the config says and whatever mode a saved grid had locked in. What a network costs is CU of its members instead
 * (docs/datacenter.md). Two string-targeted mixins so AE2 is not needed at compile time of the other mixins; optional.
 */
public final class ChannelModeMixin {

    private ChannelModeMixin() {}

    /** The config's mode (what new grids start with). */
    @Pseudo
    @Mixin(targets = "appeng.core.AEConfig", remap = false)
    public abstract static class Config {

        @Inject(method = "getChannelMode", at = @At("HEAD"), cancellable = true, require = 0)
        private void ashfall$infinite(CallbackInfoReturnable<ChannelMode> cir) {
            cir.setReturnValue(ChannelMode.INFINITE);
        }
    }

    /** The mode of a running grid (saved with it, locked once chosen). */
    @Pseudo
    @Mixin(targets = "appeng.me.service.PathingService", remap = false)
    public abstract static class Pathing {

        @Inject(method = "getChannelMode", at = @At("HEAD"), cancellable = true, require = 0)
        private void ashfall$infinite(CallbackInfoReturnable<ChannelMode> cir) {
            cir.setReturnValue(ChannelMode.INFINITE);
        }
    }
}
