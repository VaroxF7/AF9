package com.gregtechceu.gtceu.common.module;

import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import java.util.function.Function;
import com.gregtechceu.gtceu.api.transfer.bridge.FluidItems;
import com.gregtechceu.gtceu.api.item.IComponentItem;
import com.gregtechceu.gtceu.api.item.component.ThermalFluidStats;
import com.gregtechceu.gtceu.api.item.module.CapabilityProviderItemModule;
import com.gregtechceu.gtceu.api.item.module.ModuleContext;
import com.gregtechceu.gtceu.api.misc.forge.SimpleThermalFluidHandlerItemStack;
import com.gregtechceu.gtceu.api.misc.forge.ThermalFluidHandlerItemStack;
import com.gregtechceu.gtceu.common.data.item.GTDataComponents;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandlerItem;

import org.jetbrains.annotations.Nullable;

import java.util.List;

public class FluidStorageModule extends CapabilityProviderItemModule<IFluidHandlerItem> {

    public FluidStorageModule(Identifier id) {
        super(id);
    }

    @Override
    protected Object getCapabilityKey() {
        return Capabilities.Fluid.ITEM;
    }

    @Override
    protected @Nullable IFluidHandlerItem findCapability(ItemStack stack) {
        return FluidItems.get(stack);
    }

    @Override
    protected void registerCapability(RegisterCapabilitiesEvent event, Item item,
                                      Function<ItemStack, @Nullable IFluidHandlerItem> factory) {
        FluidItems.register(event, factory, item);
    }

    @Override
    public void applyInitialCapabilityData(IFluidHandlerItem newCap, ModuleContext context) {
        var moduleItemData = FluidItems.get(context.getData().getModuleItem());
        if (moduleItemData != null) newCap.fill(moduleItemData.getFluidInTank(0), IFluidHandler.FluidAction.EXECUTE);
    }

    @Override
    public ItemStack copyCapabilityDataToModuleItem(IFluidHandlerItem cap, ModuleContext context) {
        var newItem = context.getData().getModuleItem().copy();
        newItem.set(GTDataComponents.FLUID_CONTENT, SimpleFluidContent.copyOf(cap.getFluidInTank(0)));
        return newItem;
    }

    @Override
    public @Nullable IFluidHandlerItem createCapabilityForStack(ModuleContext context, ItemStack stack) {
        if (!(context.getData().getModuleItem().getItem() instanceof IComponentItem componentItem)) return null;
        ThermalFluidStats thermalStats = null;
        for (var component : componentItem.getComponents()) {
            if (component instanceof ThermalFluidStats stats) {
                thermalStats = stats;
                break;
            }
        }
        if (thermalStats == null) return null;
        if (thermalStats.allowPartialFill) {
            return new ThermalFluidHandlerItemStack(stack, thermalStats);
        }
        return new SimpleThermalFluidHandlerItemStack(stack, thermalStats);
    }

    @Override
    public void clearCapabilityFromStack(ModuleContext context, ItemStack stack) {
        stack.remove(GTDataComponents.FLUID_CONTENT);
    }

    @Override
    public Component getInfo() {
        return Component.translatable(getDescriptionLanguageKey());
    }

    @Override
    public void appendHoverText(ModuleContext moduleContext, Item.TooltipContext context, List<Component> tooltips,
                                TooltipFlag isAdvanced) {
        super.appendHoverText(moduleContext, context, tooltips, isAdvanced);
        tooltips.add(moduleContext.getData().getModuleItem().getHoverName());
        IFluidHandlerItem fluidHandler = FluidItems.get(moduleContext.getAppliedTo());
        if (fluidHandler != null) {
            FluidStack fluid = fluidHandler.getFluidInTank(0);
            int capacity = fluidHandler.getTankCapacity(0);
            tooltips.add(Component.translatable("module.gtceu.fluid_storage.current_stored", fluid.getAmount(),
                    capacity, fluid.getHoverName()));
        }
    }
}
