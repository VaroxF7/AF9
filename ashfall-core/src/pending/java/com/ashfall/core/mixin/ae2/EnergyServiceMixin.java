package com.ashfall.core.mixin.ae2;

import com.ashfall.core.datacenter.ServerRackAe2Machine;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AE2 networks need no AE power in Ashfall: what a network costs is paid in computing units of the server racks that hold it
 * (docs/datacenter.md). The grid's power state is its CU state (below), its devices draw nothing, nothing is stored and every usage figure is zero (the ME Controller
 * has no EU of its own to ask for). String target, so this needs no AE2 at compile time and skips itself where AE2 is absent;
 * each injector is optional, so an AE2 whose signature differs only loses that part.
 */
@Pseudo
@Mixin(targets = "appeng.me.service.EnergyService", remap = false)
public abstract class EnergyServiceMixin {

    @Shadow
    @Final
    appeng.me.Grid grid;

    @Shadow
    private void publicPowerState(boolean state, appeng.api.networking.IGrid grid) {
        throw new AssertionError();
    }

    @Unique
    private int ashfall$ticks;

    /**
     * The grid's power state is the CU state: powered with a server rack in the grid and CU for every member, else not (nodes, the
     * ME Controller among them, then show offline). AE2's own power logic still runs, but whatever state it posts is replaced by this.
     */
    @ModifyVariable(method = "publicPowerState", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private boolean ashfall$cuPowered(boolean state) {
        return ServerRackAe2Machine.gridPowered(grid);
    }

    /** Once a second the state is re-posted, so it follows the CU (AE2 itself only posts when its own energy changes). */
    @Inject(method = "onServerEndTick", at = @At("TAIL"), require = 0)
    private void ashfall$checkCu(CallbackInfo ci) {
        if (ashfall$ticks++ % 20 == 0) publicPowerState(ServerRackAe2Machine.gridPowered(grid), grid);
    }

    @Inject(method = "getIdlePowerUsage", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noIdleUsage(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    /** No AE power is drawn, stored or buffered: the Network Details screen shows nothing but zeros. */
    @Inject(method = "getChannelPowerUsage", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noChannelDrain(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    @Inject(method = "getMaxStoredPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noBuffer(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    @Inject(method = "getStoredPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noStored(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    @Inject(method = "getAvgPowerUsage", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noAverageUsage(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0D);
    }

    /** Taking power is always possible, and costs nothing: the amount asked for is handed out without draining a cell. */
    @Inject(method = "extractAEPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$freePower(double amount, appeng.api.config.Actionable actionable, appeng.api.config.PowerMultiplier multiplier,
                               CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(amount);
    }
}
