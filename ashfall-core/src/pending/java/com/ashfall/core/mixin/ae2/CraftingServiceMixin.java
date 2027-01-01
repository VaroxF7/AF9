package com.ashfall.core.mixin.ae2;

import com.ashfall.core.datacenter.RackCpu;
import com.ashfall.core.datacenter.ServerRackAe2Machine;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.crafting.CraftingLink;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * AE2's crafting service collects the clusters of the crafting blocks in the grid. The Crafting Calculation Mode modules of the
 * server racks in the grid are added to them ({@link RackCpu}), so they show up and are used like any crafting CPU. Optional injector.
 */
@Pseudo
@Mixin(value = CraftingService.class, remap = false)
public abstract class CraftingServiceMixin {

    @Shadow
    @Final
    private Set<CraftingCPUCluster> craftingCPUClusters;

    @Shadow
    @Final
    private IGrid grid;

    @Shadow
    public abstract void addLink(CraftingLink link);

    @Inject(method = "updateCPUClusters", at = @At("TAIL"), require = 0)
    private void ashfall$rackCpus(CallbackInfo ci) {
        for (IGridNode node : grid.getNodes()) {
            if (!(node.getOwner() instanceof ServerRackAe2Machine rack)) continue;
            for (RackCpu cpu : rack.craftingCpus()) {
                craftingCPUClusters.add(cpu.cluster);
                var link = cpu.cluster.craftingLogic.getLastLink();
                if (link instanceof CraftingLink craftingLink) addLink(craftingLink);
            }
        }
    }
}
