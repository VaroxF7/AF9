package com.gregtechceu.gtceu.integration.jade.provider;

import snownee.jade.api.fluid.JadeFluidObject;
import net.minecraft.network.chat.Component;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.misc.LockableFluidTank;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.storage.CreativeTankMachine;
import com.gregtechceu.gtceu.common.machine.storage.QuantumTankMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.MEInputHatchPartMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.MEOutputHatchPartMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferPartMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferProxyPartMachine;
import com.gregtechceu.gtceu.integration.ae2.slot.ExportOnlyAEFluidList;
import com.gregtechceu.gtceu.utils.GTMath;

import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.fluids.FluidStack;

import appeng.api.stacks.AEFluidKey;
import org.jetbrains.annotations.Nullable;
import snownee.jade.addon.universal.FluidStorageProvider;
import snownee.jade.api.Accessor;
import snownee.jade.api.view.ClientViewGroup;
import snownee.jade.api.view.FluidView;
import snownee.jade.api.view.IClientExtensionProvider;
import snownee.jade.api.view.IServerExtensionProvider;
import snownee.jade.api.view.ViewGroup;
import snownee.jade.util.FluidTextHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Custom FluidView info provider for any machines that require it
 * Currently: Quantum Tanks, Pattern Buffer Proxies
 * Defaults to Jade's normal FluidView provider
 */
public enum GTFluidStorageProvider implements IServerExtensionProvider<FluidView.Data>,
        IClientExtensionProvider<FluidView.Data, FluidView> {

    INSTANCE;

    @Override
    public Identifier getUid() {
        return GTCEu.id("custom_fluid_storage");
    }

    @Override
    public List<ClientViewGroup<FluidView>> getClientGroups(Accessor<?> accessor, List<ViewGroup<FluidView.Data>> groups) {
        return ClientViewGroup.map(groups, FluidView::readDefault, GTFluidStorageProvider::applyFlags);
    }

    @Override
    public @Nullable List<ViewGroup<FluidView.Data>> getGroups(Accessor<?> accessor) {
        if (accessor.getTarget() instanceof QuantumTankMachine qtm) {
            FluidStack stored = qtm.getStored();
            boolean empty = stored.isEmpty();
            boolean creative = qtm instanceof CreativeTankMachine;
            if (empty) {
                if (creative) return Collections.emptyList();
                if (qtm.isLocked()) stored = qtm.getLockedFluid();
            }
            var group = new ViewGroup<>(List.of(data(empty ? stored.copyWithAmount(1000) : stored, qtm.getMaxAmount())));
            if (creative) group.getExtraData().putBoolean("creative", true);
            if (empty) group.getExtraData().putBoolean("zero", true);
            return List.of(group);
        } else if (GTCEu.Mods.isAE2Loaded() && accessor.getTarget() instanceof MEPatternBufferPartMachine buffer) {
            return tankGroups(buffer);
        } else if (GTCEu.Mods.isAE2Loaded() && accessor.getTarget() instanceof MEPatternBufferProxyPartMachine proxy) {
            var buffer = proxy.getBuffer();
            if (buffer == null) return Collections.emptyList();

            return tankGroups(buffer);
        } else if (GTCEu.Mods.isAE2Loaded() && accessor.getTarget() instanceof MEInputHatchPartMachine buffer) {
            var tanks = ((ExportOnlyAEFluidList) buffer.tank).getInventory();
            List<FluidView.Data> list = new ArrayList<>(tanks.length);
            for (var storage : tanks) {
                var stack = storage.getFluid();
                if (stack.isEmpty()) continue;
                int capacity = storage.getFluidConfig().getAmount();
                capacity = (capacity == 1 ? stack.getAmount() : capacity);
                list.add(data(stack, capacity));
            }
            return list.isEmpty() ? Collections.emptyList() : List.of(new ViewGroup<>(list));
        } else if (GTCEu.Mods.isAE2Loaded() && accessor.getTarget() instanceof MEOutputHatchPartMachine hatch) {
            List<FluidView.Data> list = new ArrayList<>();
            var iterator = hatch.storageIterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getKey() instanceof AEFluidKey fluidKey) {
                    FluidStack stack = fluidKey.toStack(GTMath.saturatedCast(entry.getLongValue()));
                    list.add(data(stack, entry.getLongValue()));
                }
            }
            return list.isEmpty() ? Collections.emptyList() : List.of(new ViewGroup<>(list));
        } else if (accessor.getTarget() instanceof FluidHatchPartMachine hatch &&
                hatch.tank instanceof LockableFluidTank lockableFluidTank) {
                    if (hatch.tank.getTanks() == 1 && hatch.tank.getFluidInTank(0).isEmpty() &&
                            lockableFluidTank.isLocked()) {
                        FluidStack stored = lockableFluidTank.getLockedFluid().getFluid();
                        var group = new ViewGroup<>(
                                List.of(data(stored.copyWithAmount(1000), hatch.tank.getTankCapacity(0))));
                        group.getExtraData().putBoolean("zero", true);
                        return List.of(group);
                    }
                }

        return FluidStorageProvider.Extension.INSTANCE.getGroups(accessor);
    }

    private static FluidView.Data data(FluidStack stack, long capacity) {
        return new FluidView.Data(JadeFluidObject.of(stack.getFluid(), stack.getAmount(),
                stack.getComponentsPatch()), capacity);
    }

    private static List<ViewGroup<FluidView.Data>> tankGroups(MEPatternBufferPartMachine buffer) {
        var tank = buffer.getShareTank();
        List<FluidView.Data> list = new ArrayList<>(tank.getTanks());
        for (var storage : tank.getStorages()) {
            FluidStack stack = storage.getFluid();
            if (stack.isEmpty()) continue;
            list.add(data(stack, storage.getCapacity()));
        }
        return list.isEmpty() ? Collections.emptyList() : Collections.singletonList(new ViewGroup<>(list));
    }

    // An empty locked tank is sent with a placeholder amount, because Jade shows no fluid for an amount of 0
    private static void applyFlags(ViewGroup<FluidView.Data> group, ClientViewGroup<FluidView> clientGroup) {
        boolean creative = group.getExtraData().contains("creative");
        boolean zero = group.getExtraData().contains("zero");
        if (!creative && !zero) return;
        for (FluidView view : clientGroup.views) {
            if (zero) {
                view.current = FluidTextHelper.getMillibuckets(0, true);
                view.ratio = 0;
            }
            if (creative) view.max = Component.literal("∞");
        }
    }
}
