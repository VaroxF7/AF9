package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.fluids.FluidProperties;
import com.ashfall.core.common.Contents;
import com.ashfall.core.machine.console.ConsoleWidget;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Supercooling Cryostat (structure and recipes in KubeJS). HV: needs 4A of HV (two 2A hatches) to run at all, perfect
 * overclocks above that. Two modes: dense cooling (a gas is compressed and chilled into its dense liquid, the
 * intermediate) and supercooling (the dense liquid goes back in and comes out supercooled, rated at an effective
 * {@value #SUPERCOOLED_KELVIN} K). The supercooled fluids are what the coolant hatches accept.
 */
public class SupercoolerMachine extends ProcessMachine {

    /** Effective temperature the supercooling mode is rated at (the fluids themselves sit at 1 K). */
    public static final int SUPERCOOLED_KELVIN = -5000;
    /** Amps of HV the cryostat needs, like the recipes draw them. */
    public static final int AMPERAGE = 4;
    public static final long MIN_EUT = (long) GTValues.VA[GTValues.HV] * AMPERAGE;
    private static final int[] COLORS = { 0xFF7DD3FC, 0xFFA78BFA };

    public SupercoolerMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public String titleKey() {
        return "ashfall.supercooling_cryostat.console.title";
    }

    @Override
    public int modeColor(int index) {
        return COLORS[Math.max(0, Math.min(COLORS.length - 1, index))];
    }

    @Override
    public long minimumEUt() {
        return MIN_EUT;
    }

    private boolean isSupercooling() {
        return getRecipeType() != null && getRecipeType().id.getPath().equals("supercooling");
    }

    @Override
    public List<Component> infoLines() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("ashfall.supercooling_cryostat.console.gate",
                ConsoleWidget.compact(MIN_EUT)));
        GTRecipe recipe = getRecipeLogic().isWorking() ? getRecipeLogic().getLastRecipe() : null;
        FluidStack in = firstFluid(recipe, true);
        FluidStack out = firstFluid(recipe, false);
        if (!in.isEmpty() && !out.isEmpty()) {
            int from = FluidProperties.getTemperature(in);
            int to = isSupercooling() ? SUPERCOOLED_KELVIN : FluidProperties.getTemperature(out);
            double fraction = getRecipeLogic().getDuration() <= 0 ? 0 :
                    (double) getRecipeLogic().getProgress() / getRecipeLogic().getDuration();
            lines.add(Component.translatable("ashfall.supercooling_cryostat.console.chamber",
                    Math.round(from + (to - from) * fraction)));
            lines.add(Component.translatable("ashfall.supercooling_cryostat.console.target", from, to));
        } else {
            lines.add(Component.translatable("ashfall.supercooling_cryostat.console.target_idle",
                    isSupercooling() ? SUPERCOOLED_KELVIN : 20));
        }
        return lines;
    }

    private static FluidStack firstFluid(GTRecipe recipe, boolean input) {
        if (recipe == null) return FluidStack.EMPTY;
        var contents = (input ? recipe.inputs : recipe.outputs).getOrDefault(FluidRecipeCapability.CAP, List.of());
        for (Content content : contents) {
            if (!Contents.fluid(content).isEmpty()) {
                return Contents.fluid(content);
            }
        }
        return FluidStack.EMPTY;
    }
}
