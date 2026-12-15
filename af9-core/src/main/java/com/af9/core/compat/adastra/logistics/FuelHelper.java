package com.af9.core.compat.adastra.logistics;

import earth.terrarium.adastra.common.entities.vehicles.Rocket;
import earth.terrarium.adastra.common.entities.vehicles.Rover;
import earth.terrarium.adastra.common.entities.vehicles.Vehicle;
import earth.terrarium.adastra.common.tags.ModFluidTags;
import earth.terrarium.botarium.common.fluid.FluidConstants;
import earth.terrarium.botarium.common.fluid.base.FluidContainer;
import earth.terrarium.botarium.common.fluid.base.FluidHolder;

import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What the Fuel Loader fills: a vehicle's fuel tank and the fluid tag it takes. Ported from the Ad Astra: Giselle Addon's
 * {@code VehicleHelper} and {@code FluidPredicates} (MIT, Copyright (c) 2021 gisellevonbingen).
 */
public final class FuelHelper {

    /** A tank and the tag of the fluids it accepts. */
    public record Tank(FluidContainer container, TagKey<Fluid> tag) {}

    /** Vehicles that are not Ad Astra's own and have a fuel tank (the Cargo Rocket) say so by this. */
    public interface HasFuelTank {
        FluidContainer fuelContainer();

        TagKey<Fluid> fuelTag();
    }

    private static final List<TagKey<Fluid>> FUEL_TAGS = List.of(ModFluidTags.TIER_1_ROVER_FUEL, ModFluidTags.TIER_1_ROCKET_FUEL,
            ModFluidTags.TIER_2_ROCKET_FUEL, ModFluidTags.TIER_3_ROCKET_FUEL, ModFluidTags.TIER_4_ROCKET_FUEL);

    private FuelHelper() {}

    /** The tank of a vehicle that takes fuel, or null. */
    @Nullable
    public static Tank tankOf(net.minecraft.world.entity.Entity vehicle) {
        if (vehicle instanceof HasFuelTank own) return new Tank(own.fuelContainer(), own.fuelTag());
        if (vehicle instanceof Rocket rocket) {
            Rocket.RocketProperties properties = Rocket.ROCKET_TO_PROPERTIES.get(rocket.getType());
            return properties == null ? null : new Tank(rocket.fluidContainer(), properties.fuel());
        }
        if (vehicle instanceof Rover rover) return new Tank(rover.fluidContainer(), ModFluidTags.TIER_1_ROVER_FUEL);
        return null;
    }

    /** Whether a fluid is a fuel of any Ad Astra vehicle. */
    @SuppressWarnings("deprecation")
    public static boolean isFuel(Fluid fluid) {
        for (TagKey<Fluid> tag : FUEL_TAGS) {
            if (fluid.is(tag)) return true;
        }
        return false;
    }

    /** Millibuckets in the units of Botarium's fluid amounts. */
    public static long toUnits(long millibuckets) {
        return FluidConstants.fromMillibuckets(millibuckets);
    }

    public static long toMillibuckets(long units) {
        return FluidConstants.toMillibuckets(units);
    }

    /**
     * Fills the vehicle's tank from a Forge tank, at most {@code rate} millibuckets, and only with fluid of the vehicle's tag.
     * @return the millibuckets moved
     */
    public static int give(net.minecraftforge.fluids.capability.templates.FluidTank from, Tank target, int rate) {
        net.minecraftforge.fluids.FluidStack stack = from.getFluid();
        if (stack.isEmpty()) return 0;
        FluidHolder offer = FluidHolder.of(stack.getFluid(), toUnits(Math.min(stack.getAmount(), rate)));
        if (!offer.is(target.tag())) return 0;
        long accepted = target.container().insertFluid(offer, true);
        int millibuckets = (int) toMillibuckets(accepted);
        if (millibuckets <= 0) return 0;
        target.container().insertFluid(offer.copyWithAmount(toUnits(millibuckets)), false);
        from.drain(millibuckets, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        return millibuckets;
    }

    /**
     * Moves up to {@code unitsToMove} of the fluid in {@code from} (only those of the tag) into {@code to}.
     * @return what moved
     */
    public static FluidHolder move(FluidContainer from, FluidContainer to, TagKey<Fluid> tag, long unitsToMove) {
        for (FluidHolder fluid : from.getFluids()) {
            if (fluid.isEmpty() || !fluid.is(tag)) continue;
            FluidHolder offered = from.extractFluid(fluid.copyWithAmount(unitsToMove), true);
            if (offered.isEmpty()) continue;
            long accepted = to.insertFluid(offered, true);
            if (accepted <= 0) continue;
            FluidHolder moved = offered.copyWithAmount(accepted);
            from.extractFluid(moved, false);
            to.insertFluid(moved, false);
            return moved;
        }
        return FluidHolder.empty();
    }
}
