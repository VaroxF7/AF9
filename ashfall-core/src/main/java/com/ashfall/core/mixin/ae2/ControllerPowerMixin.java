package com.ashfall.core.mixin.ae2;

import net.minecraft.core.Direction;
import net.neoforged.neoforge.capabilities.Capabilities;

import net.neoforged.neoforge.transfer.energy.EnergyHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The ME Controller holds no energy in Ashfall: a network runs on computing units (docs/datacenter.md), so its internal buffer is
 * zero (no AE stored or maximum in the tooltips), nothing can be pushed into it, and it offers no Forge Energy capability (no
 * FE). The Controller shares its power code with the energy cells and acceptors, so each injector checks the block entity's
 * class first. String target, optional injectors, as {@link EnergyServiceMixin}.
 */
@Pseudo
@Mixin(targets = "appeng.blockentity.powersink.AEBasePoweredBlockEntity")
public abstract class ControllerPowerMixin {

    private boolean ashfall$isController() {
        return getClass().getName().equals("appeng.blockentity.networking.ControllerBlockEntity");
    }

    @Inject(method = "getAEMaxPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noMax(CallbackInfoReturnable<Double> cir) {
        if (ashfall$isController()) cir.setReturnValue(0D);
    }

    @Inject(method = "getAECurrentPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noCurrent(CallbackInfoReturnable<Double> cir) {
        if (ashfall$isController()) cir.setReturnValue(0D);
    }

    @Inject(method = "injectAEPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noInject(double amount, appeng.api.config.Actionable mode, CallbackInfoReturnable<Double> cir) {
        if (ashfall$isController()) cir.setReturnValue(amount);
    }

    @Inject(method = "getEnergyStorage", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$noForgeEnergy(Direction side, CallbackInfoReturnable<EnergyHandler> cir) {
        if (ashfall$isController()) cir.setReturnValue(null);
    }
}
