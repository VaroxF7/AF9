package com.af9.core.datacenter;

import com.af9.core.AF9Core;

import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The data center (docs/datacenter.md): what the racks, modules, Coolant Distribution Unit and Evaporation Tower have in
 * common. Registrations: the modules ({@code AF9Items}), the tower's blocks and the rack's top half ({@code AF9Blocks}), the
 * two coolant fluids ({@code AF9Materials#datacenter}), the machines ({@code startup.machines.DatacenterMachines}).
 */
@SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
public final class Datacenter {

    private Datacenter() {}

    public static final String COOLING_FLUID = "cooling_fluid", HOT_COOLING_FLUID = "hot_cooling_fluid", FISH_OIL = "fish_oil";

    /**
     * How much cooling a mB of Fish Oil does against a mB of the coolant: a third. It is also used up (a rack gives no hot fluid
     * back from it, nothing to recycle in the Evaporation Tower), so a rack on Fish Oil needs about three times the flow
     * and a steady supply.
     */
    public static final float FISH_OIL_FACTOR = 0.3F;

    /** The fluid the racks cool on (GregTech material {@code gtceu:cooling_fluid}). */
    public static Fluid coolingFluid() {
        return GTMaterials.get(COOLING_FLUID).getFluid();
    }

    /** What it turns into (GregTech material {@code gtceu:hot_cooling_fluid}). */
    public static Fluid hotCoolingFluid() {
        return GTMaterials.get(HOT_COOLING_FLUID).getFluid();
    }

    public static boolean isCoolingFluid(FluidStack stack) {
        return is(stack, COOLING_FLUID);
    }

    /** Fish Oil (GregTech's own): a poor emergency coolant, see {@link #FISH_OIL_FACTOR}. */
    public static boolean isFishOil(FluidStack stack) {
        return is(stack, FISH_OIL);
    }

    /** What a rack's coolant tank takes: the coolant, or Fish Oil. */
    public static boolean isCoolant(FluidStack stack) {
        return isCoolingFluid(stack) || isFishOil(stack);
    }

    public static boolean isHotCoolingFluid(FluidStack stack) {
        return is(stack, HOT_COOLING_FLUID);
    }

    private static boolean is(FluidStack stack, String path) {
        if (stack.isEmpty()) return false;
        ResourceLocation id = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
        return id != null && id.getNamespace().equals("gtceu") && id.getPath().equals(path);
    }

    public static Item item(RackModuleType type) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(AF9Core.MOD_ID, type.id));
    }

    public static ItemStack stack(RackModuleType type) {
        return new ItemStack(item(type));
    }

    /** Puts a module into the player's hands, or drops it at their feet when the inventory is full. */
    public static void give(Player player, RackModuleType type) {
        player.getInventory().placeItemBackInInventory(stack(type));
    }
}
