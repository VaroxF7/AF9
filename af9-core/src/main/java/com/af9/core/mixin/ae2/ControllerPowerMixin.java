package com.af9.core.mixin.ae2;

import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The ME Controller holds no energy in AF9: a network runs on computing units (docs/datacenter.md), so its internal buffer is
 * zero (no AE stored or maximum in the tooltips), nothing can be pushed into it, and it offers no Forge Energy capability (no
 * FE). The Controller shares its power code with the energy cells and acceptors, so each injector checks the block entity's
 * class first. String target, optional injectors, as {@link EnergyServiceMixin}.
 */
@Pseudo
@Mixin(targets = "appeng.blockentity.powersink.AEBasePoweredBlockEntity", remap = false)
public abstract class ControllerPowerMixin {

    private boolean af9$isController() {
        return getClass().getName().equals("appeng.blockentity.networking.ControllerBlockEntity");
    }

    @Inject(method = "getAEMaxPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noMax(CallbackInfoReturnable<Double> cir) {
        if (af9$isController()) cir.setReturnValue(0D);
    }

    @Inject(method = "getAECurrentPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noCurrent(CallbackInfoReturnable<Double> cir) {
        if (af9$isController()) cir.setReturnValue(0D);
    }

    @Inject(method = "injectAEPower", at = @At("HEAD"), cancellable = true, require = 0)
    private void af9$noInject(double amount, appeng.api.config.Actionable mode, CallbackInfoReturnable<Double> cir) {
        if (af9$isController()) cir.setReturnValue(amount);
    }

    @Inject(method = "getCapability(Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private <T> void af9$noForgeEnergy(Capability<T> cap, Direction side, CallbackInfoReturnable<LazyOptional<T>> cir) {
        if (cap == ForgeCapabilities.ENERGY && af9$isController()) cir.setReturnValue(LazyOptional.empty());
    }
}
