package com.gregtechceu.gtceu.api.fluids;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * The physical values of fluids that the game itself doesn't store anymore.
 * <p>
 * GregTech's own fluids know their exact values, everything else is estimated from what the fluid is tagged as.
 */
public final class FluidProperties {

    private static final int DEFAULT_TEMPERATURE = 300;
    private static final int LAVA_TEMPERATURE = 1300;

    private FluidProperties() {}

    /**
     * @return the temperature of the fluid in Kelvin
     */
    public static int getTemperature(Fluid fluid) {
        if (fluid instanceof GTFluid gtFluid) {
            return gtFluid.getTemperature();
        }
        return fluid.defaultFluidState().is(FluidTags.LAVA) ? LAVA_TEMPERATURE : DEFAULT_TEMPERATURE;
    }

    /**
     * @return the temperature of the fluid in Kelvin
     */
    public static int getTemperature(FluidStack stack) {
        return getTemperature(stack.getFluid());
    }

    /**
     * @return whether the fluid rises instead of falling
     */
    public static boolean isLighterThanAir(Fluid fluid) {
        if (fluid instanceof GTFluid gtFluid) {
            return gtFluid.getDensity() <= 0;
        }
        return fluid.defaultFluidState().is(Tags.Fluids.GASEOUS);
    }
}
