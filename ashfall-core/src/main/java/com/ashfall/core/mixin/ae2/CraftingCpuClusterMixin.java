package com.ashfall.core.mixin.ae2;

import com.ashfall.core.datacenter.RackCpu;

import appeng.api.networking.IGridNode;
import appeng.me.cluster.implementations.CraftingCPUCluster;

import net.minecraft.server.level.ServerLevel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AE2's crafting CPU asks its core crafting block for its node, level and saving. A CPU of a server rack ({@link RackCpu}) has no
 * crafting block: the rack answers instead. AE2's own CPUs are not touched. Optional injectors.
 */
@Pseudo
@Mixin(value = CraftingCPUCluster.class)
public abstract class CraftingCpuClusterMixin {

    @Inject(method = "getNode", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$node(CallbackInfoReturnable<IGridNode> cir) {
        RackCpu cpu = RackCpu.of(this);
        if (cpu != null) cir.setReturnValue(cpu.node());
    }

    @Inject(method = "getLevel", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$level(CallbackInfoReturnable<ServerLevel> cir) {
        RackCpu cpu = RackCpu.of(this);
        if (cpu != null) cir.setReturnValue((ServerLevel) cpu.host.getLevel());
    }

    @Inject(method = "markDirty", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$dirty(CallbackInfo ci) {
        if (RackCpu.of(this) != null) ci.cancel();
    }

    @Inject(method = "done", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$done(CallbackInfo ci) {
        if (RackCpu.of(this) != null) ci.cancel();
    }

    @Inject(method = "breakCluster", at = @At("HEAD"), cancellable = true, require = 0)
    private void ashfall$break(CallbackInfo ci) {
        if (RackCpu.of(this) != null) ci.cancel();
    }
}
