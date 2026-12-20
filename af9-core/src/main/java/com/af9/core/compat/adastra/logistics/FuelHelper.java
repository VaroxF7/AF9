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
     * Empties a container item (bucket, canister) into the tank: up to {@code rate} millibuckets, but a bucket only gives its
     * whole content (Forge's bucket wrapper refuses to drain less than 1000 mB), and then only when that fits.
     * @return the millibuckets moved
     */
    public static int emptyItemInto(net.minecraftforge.fluids.capability.IFluidHandlerItem handler,
                                    net.minecraftforge.fluids.capability.templates.FluidTank tank, int rate) {
        int space = tank.getSpace();
        if (space <= 0) return 0;
        var simulate = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE;
        var execute = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        net.minecraftforge.fluids.FluidStack wanted = handler.drain(Math.min(rate, space), simulate);
        if (wanted.isEmpty()) {
            for (int i = 0; i < handler.getTanks() && wanted.isEmpty(); i++) {
                int whole = handler.getFluidInTank(i).getAmount();
                if (whole > 0 && whole <= space) wanted = handler.drain(whole, simulate);
            }
        }
        if (wanted.isEmpty() || !tank.isFluidValid(wanted)) return 0;
        if (tank.fill(wanted, simulate) < wanted.getAmount()) return 0;
        tank.fill(wanted, execute);
        handler.drain(new net.minecraftforge.fluids.FluidStack(wanted, wanted.getAmount()), execute);
        return wanted.getAmount();
    }

    /**
     * Fills a container item from the tank: up to {@code rate} millibuckets, or a whole bucket (1000 mB) when the item takes
     * nothing less.
     * @return the millibuckets moved
     */
    public static int fillItemFrom(net.minecraftforge.fluids.capability.IFluidHandlerItem handler,
                                   net.minecraftforge.fluids.capability.templates.FluidTank tank, int rate) {
        if (tank.isEmpty()) return 0;
        var simulate = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE;
        var execute = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        net.minecraftforge.fluids.FluidStack offer = new net.minecraftforge.fluids.FluidStack(tank.getFluid(), Math.min(rate, tank.getFluidAmount()));
        int accepted = handler.fill(offer, simulate);
        if (accepted <= 0 && tank.getFluidAmount() >= 1000) {
            offer = new net.minecraftforge.fluids.FluidStack(tank.getFluid(), 1000);
            accepted = handler.fill(offer, simulate);
        }
        if (accepted <= 0) return 0;
        accepted = handler.fill(new net.minecraftforge.fluids.FluidStack(offer, accepted), execute);
        if (accepted > 0) tank.drain(accepted, execute);
        return accepted;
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
