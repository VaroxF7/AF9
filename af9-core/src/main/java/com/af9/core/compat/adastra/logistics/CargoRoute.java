package com.af9.core.compat.adastra.logistics;

import earth.terrarium.adastra.api.planets.Planet;
import earth.terrarium.adastra.api.planets.PlanetApi;
import earth.terrarium.adastra.common.config.AdAstraConfig;
import earth.terrarium.adastra.common.planets.AdAstraData;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

/**
 * Can a Cargo Rocket fly from here to that launch pad, and what does it cost? The rules, in the order they are checked:
 * <ol>
 *   <li>the pad it stands on is in a dimension a rocket can launch from (an Ad Astra planet, or any dimension where the
 *       Ad Astra config allows launching from anywhere);</li>
 *   <li>the destination is a landable planet (not an orbit), not one the Ad Astra config disables, and its tier is not
 *       above the rocket's tier;</li>
 *   <li>the fuel: a launch costs {@value #BASE_COST} millibuckets (a third with efficient fuel, as in Ad Astra), plus
 *       a little for distance on the same planet, {@value #OTHER_DIMENSION_COST} for another dimension of the same planet
 *       (a moon base is that), {@value #OTHER_PLANET_COST} for another planet and {@value #OTHER_SYSTEM_COST} for another
 *       solar system. More than the tank holds is too far; less than the tank has is not enough fuel yet.</li>
 * </ol>
 */
public final class CargoRoute {

    public static final int BASE_COST = 3000;
    public static final int OTHER_DIMENSION_COST = 1000;
    public static final int OTHER_PLANET_COST = 4000;
    public static final int OTHER_SYSTEM_COST = 12000;
    /** Blocks of distance on the same planet per millibucket of extra fuel: 64 blocks a bucket's thousandth. */
    private static final double BLOCKS_PER_MB = 64.0;

    /** The answer; the order is the order of the checks (the screen has a text for each). */
    public enum Status {
        OK, NO_PAD, NO_ROCKET, ROCKET_BUSY, NO_TARGET, SAME_PAD, TARGET_GONE, SOURCE_NOT_LAUNCHABLE, TARGET_NOT_PLANET,
        PLANET_DISABLED, TIER_TOO_LOW, TOO_FAR, NOT_ENOUGH_FUEL, TARGET_BUSY;

        public static Status of(int ordinal) {
            Status[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NO_TARGET;
        }
    }

    /** The status and the fuel the flight takes (millibuckets; 0 where it was not worked out). */
    public record Result(Status status, int cost) {
        public boolean ok() {
            return status == Status.OK;
        }
    }

    private CargoRoute() {}

    /**
     * @param tier           the rocket's tier
     * @param fuel           millibuckets in the tank
     * @param capacity       the tank's size in millibuckets
     * @param efficient      whether the fuel in the tank is an efficient fuel
     * @param targetBusy     whether another rocket stands on, or is flying to, the destination pad (one at a time)
     * @param targetKnown    whether the destination is still a launch pad (the registry check, done by the caller)
     */
    public static Result evaluate(ResourceKey<Level> fromDimension, BlockPos fromPos, @Nullable GlobalPos target, int tier,
                                  int fuel, int capacity, boolean efficient, boolean targetKnown, boolean targetBusy) {
        if (target == null) return new Result(Status.NO_TARGET, 0);
        if (target.dimension().equals(fromDimension) && isSamePad(fromPos, target.pos())) return new Result(Status.SAME_PAD, 0);
        if (!targetKnown) return new Result(Status.TARGET_GONE, 0);
        if (targetBusy) return new Result(Status.TARGET_BUSY, 0);
        if (!AdAstraConfig.launchFromAnywhere && !AdAstraData.canLaunchFrom(fromDimension)) {
            return new Result(Status.SOURCE_NOT_LAUNCHABLE, 0);
        }
        ResourceKey<Level> targetPlanetKey = AdAstraData.getPlanetLocation(target.dimension());
        Planet targetPlanet = targetPlanetKey == null ? null : PlanetApi.API.getPlanet(targetPlanetKey);
        if (targetPlanet == null || targetPlanet.isSpace()) return new Result(Status.TARGET_NOT_PLANET, 0);
        for (String disabled : AdAstraConfig.disabledPlanets.split(",")) {
            if (disabled.trim().equals(targetPlanet.dimension().location().toString())) return new Result(Status.PLANET_DISABLED, 0);
        }
        if (tier < targetPlanet.tier()) return new Result(Status.TIER_TOO_LOW, 0);

        int cost = BASE_COST;
        if (target.dimension().equals(fromDimension)) {
            double dx = target.pos().getX() - fromPos.getX();
            double dz = target.pos().getZ() - fromPos.getZ();
            cost += (int) Math.min(1_000_000, Math.sqrt(dx * dx + dz * dz) / BLOCKS_PER_MB);
        } else {
            ResourceKey<Level> fromPlanetKey = AdAstraData.getPlanetLocation(fromDimension);
            Planet fromPlanet = fromPlanetKey == null ? null : PlanetApi.API.getPlanet(fromPlanetKey);
            if (fromPlanetKey != null && fromPlanetKey.equals(targetPlanetKey)) {
                cost += OTHER_DIMENSION_COST;
            } else if (fromPlanet != null && fromPlanet.solarSystem().equals(targetPlanet.solarSystem())) {
                cost += OTHER_PLANET_COST;
            } else {
                cost += OTHER_SYSTEM_COST;
            }
        }
        if (efficient) cost = Math.max(1, cost / 3);
        if (cost > capacity) return new Result(Status.TOO_FAR, cost);
        if (cost > fuel) return new Result(Status.NOT_ENOUGH_FUEL, cost);
        return new Result(Status.OK, cost);
    }

    /** The pads are told apart by their centre block. */
    private static boolean isSamePad(BlockPos rocketPos, BlockPos targetCentre) {
        return Math.abs(rocketPos.getX() - targetCentre.getX()) <= 1 && Math.abs(rocketPos.getY() - targetCentre.getY()) <= 1
                && Math.abs(rocketPos.getZ() - targetCentre.getZ()) <= 1;
    }
}
