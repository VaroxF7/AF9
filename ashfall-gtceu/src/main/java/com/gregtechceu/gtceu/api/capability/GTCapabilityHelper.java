package com.gregtechceu.gtceu.api.capability;

import com.gregtechceu.gtceu.api.transfer.handler.IItemHandlerModifiable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.Container;
import com.gregtechceu.gtceu.api.transfer.handler.InvWrapper;
import com.gregtechceu.gtceu.api.transfer.bridge.EnergyStorageAdapter;
import com.gregtechceu.gtceu.api.transfer.bridge.FluidHandlerAdapter;
import com.gregtechceu.gtceu.api.transfer.bridge.ItemHandlerAdapter;
import com.gregtechceu.gtceu.api.transfer.bridge.EnergyItems;
import com.gregtechceu.gtceu.api.item.module.IModularItem;
import com.gregtechceu.gtceu.api.item.spoilage.ISpoilableItem;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.common.capability.MedicalConditionTracker;
import com.gregtechceu.gtceu.common.data.GTAttachmentTypes;
import com.gregtechceu.gtceu.core.mixins.neoforge.BlockCapabilityAccessor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import com.gregtechceu.gtceu.api.transfer.handler.IEnergyStorage;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;
import com.gregtechceu.gtceu.api.transfer.handler.IItemHandler;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class GTCapabilityHelper {

    @SuppressWarnings("unchecked")
    public static <T, C extends @Nullable Object> boolean isBlockRegistered(BlockCapability<T, C> capability, Block block) {
        Objects.requireNonNull(capability);
        Objects.requireNonNull(block);
        return ((BlockCapabilityAccessor<T, C>) (Object) capability).gtceu$getProviders().containsKey(block);
    }

    @Nullable
    public static IElectricItem getElectricItem(ItemStack itemStack) {
        return itemStack.getCapability(GTCapability.CAPABILITY_ELECTRIC_ITEM);
    }

    @Nullable
    public static IEnergyStorage getForgeEnergyItem(ItemStack itemStack) {
        return EnergyItems.get(itemStack);
    }

    @Nullable
    public static IItemHandler getItemHandler(Level level, BlockPos pos, @Nullable Direction side) {
        return ItemHandlerAdapter.unwrap(level.getCapability(Capabilities.Item.BLOCK, pos, side));
    }

    @Nullable
    public static IFluidHandler getFluidHandler(Level level, BlockPos pos, @Nullable Direction side) {
        return FluidHandlerAdapter.unwrap(level.getCapability(Capabilities.Fluid.BLOCK, pos, side));
    }

    @Nullable
    public static IEnergyContainer getEnergyContainer(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_ENERGY_CONTAINER, pos, side);
    }

    @Nullable
    public static IEnergyInfoProvider getEnergyInfoProvider(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_ENERGY_INFO_PROVIDER, pos, side);
    }

    @Nullable
    public static ICoverable getCoverable(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_COVERABLE, pos, side);
    }

    @Nullable
    public static RecipeLogic getRecipeLogic(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_RECIPE_LOGIC, pos, side);
    }

    @Nullable
    public static IWorkable getWorkable(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_WORKABLE, pos, side);
    }

    @Nullable
    public static IControllable getControllable(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_CONTROLLABLE, pos, side);
    }

    @Nullable
    public static IEnergyStorage getForgeEnergy(Level level, BlockPos pos, @Nullable Direction side) {
        return EnergyStorageAdapter.unwrap(level.getCapability(Capabilities.Energy.BLOCK, pos, side));
    }

    /**
     * The items in a block, as the stacks themselves instead of copies of them if the block allows it.
     */
    @Nullable
    public static IItemHandler getStoredItems(Level level, BlockPos pos, @Nullable Direction side) {
        if (level.getBlockEntity(pos) instanceof Container container) return new InvWrapper(container);
        return getItemHandler(level, pos, side);
    }

    /**
     * Everything an entity carries, as the stacks themselves instead of copies of them.
     */
    @Nullable
    public static IItemHandlerModifiable getStoredItems(Entity entity) {
        return switch (entity) {
            case Player player -> new InvWrapper(player.getInventory());
            case Container container -> new InvWrapper(container);
            default -> null;
        };
    }

    @Nullable
    public static ILaserContainer getLaser(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_LASER, pos, side);
    }

    @Nullable
    public static IOpticalComputationProvider getOpticalComputationProvider(Level level, BlockPos pos,
                                                                            @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_COMPUTATION_PROVIDER, pos, side);
    }

    @Nullable
    public static IDataAccessHatch getDataAccess(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_DATA_ACCESS, pos, side);
    }

    @Nullable
    public static IHazardParticleContainer getHazardContainer(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_HAZARD_CONTAINER, pos, side);
    }

    public static MedicalConditionTracker getMedicalConditionTracker(@NotNull Player entity) {
        return entity.getData(GTAttachmentTypes.MEDICAL_CONDITION_TRACKER);
    }

    @Nullable
    public static IMonitorComponent getMonitorComponent(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(GTCapability.CAPABILITY_MONITOR_COMPONENT, pos, side);
    }

    @Nullable
    public static IModularItem getModularItem(ItemStack stack) {
        return stack.getCapability(GTCapability.CAPABILITY_MODULAR_ITEM);
    }

    @Nullable
    public static ISpoilableItem getSpoilable(ItemStack stack) {
        return stack.getCapability(GTCapability.CAPABILITY_SPOILABLE_ITEM);
    }
}
