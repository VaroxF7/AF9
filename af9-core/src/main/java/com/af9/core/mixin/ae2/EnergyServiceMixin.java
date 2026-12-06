package com.af9.core.mixin.ae2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AE2 networks need no AE power in AF9: what a network costs is paid in computing units of the server racks that hold it
 * (docs/datacenter.md), so the grid is always powered, its devices draw nothing, nothing is stored and every usage figure is zero (the ME Controller
 * has no EU of its own to ask for). String target, so this needs no AE2 at compile time and skips itself where AE2 is absent;
 * each injector is optional, so an AE2 whose signature differs only loses that part.
 */
@Pseudo
@Mixin(targets = "appeng.me.service.EnergyService", remap = false)
public abstract class EnergyServiceMixin {

    @Inject(method = "isNetworkPowered", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$alwaysPowered(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(true);
    }

    @Inject(method = "getIdlePowerUsage", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noIdleUsage(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    /** No AE power is drawn, stored or buffered: the Network Details screen shows nothing but zeros. */
    @Inject(method = "getChannelPowerUsage", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noChannelDrain(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    @Inject(method = "getMaxStoredPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noBuffer(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    @Inject(method = "getStoredPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noStored(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    @Inject(method = "getAvgPowerUsage", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noAverageUsage(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    /** Taking power is always possible, and costs nothing: the amount asked for is handed out without draining a cell. */
    @Inject(method = "extractAEPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$freePower(double amount, appeng.api.config.Actionable actionable, appeng.api.config.PowerMultiplier multiplier,
                               CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(amount);
    }
}
