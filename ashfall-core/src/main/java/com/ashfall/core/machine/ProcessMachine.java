package com.ashfall.core.machine;

import com.ashfall.core.common.Contents;
import com.ashfall.core.common.IPowerGated;
import com.ashfall.core.machine.console.ConsoleWidget;
import com.ashfall.core.machine.console.ProcessConsoleWidget;
import com.ashfall.core.machine.part.CoolantHatchPartMachine;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.common.machine.multiblock.part.MaintenanceHatchPartMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import com.ashfall.core.ui.Widget;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.List;

/**
 * Base of the Ashfall process multiblocks with a console (Supercooling Cryostat, Particle Accelerator): power gate,
 * mode selection, status, what the running recipe makes and the coolant in the coolant hatches. The console and the
 * Jade tooltip both read it from here.
 */
public abstract class ProcessMachine extends AshfallMultiblock implements IPowerGated {

    protected ProcessMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    protected ProcessMachine(BlockEntityCreationInfo holder, com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic logic) {
        super(holder, logic);
    }

    /** Console title key. */
    public abstract String titleKey();

    /** ARGB colour of a mode (recipe type index) in the console. */
    public abstract int modeColor(int index);

    /** Whether the machine takes its fluids from coolant hatches (and so can run dry). */
    public boolean usesCoolant() {
        return false;
    }

    /** EU/t below which the machine cannot run any of its recipes (shown as "no power"). */
    public long minimumEUt() {
        return 0;
    }

    /** Machine-specific console / Jade lines (server side; translated on the client). */
    public abstract List<Component> infoLines();

    /** How many of {@link #infoLines()} the console shows: it is that much taller for more than the usual four. */
    public int consoleLines() {
        return 4;
    }

    /** The Jade tooltip's lines: the console's, unless a machine says less there. */
    public List<Component> jadeLines() {
        return infoLines();
    }

    @Override
    protected Widget createUIWidget() {
        return ProcessConsoleWidget.create(this);
    }

    //////////////////////////////////////
    // ********* Machine state ********//
    //////////////////////////////////////

    @Override
    public long getAvailableEUt() {
        return energyContainer == null || !isFormed() ? 0 :
                energyContainer.getInputVoltage() * energyContainer.getInputAmperage();
    }

    public boolean hasMaintenanceProblems() {
        return getParts().stream().anyMatch(part -> part instanceof MaintenanceHatchPartMachine maintenance &&
                maintenance.hasMaintenanceProblems());
    }

    /** EU/t of the running (or last) recipe, 0 if there is none. */
    public long getNeededEUt() {
        GTRecipe recipe = getRecipeLogic().getLastRecipe();
        return recipe == null ? 0 : RecipeHelper.getRealEUt(recipe).getTotalEU();
    }

    public static String modeKey(GTRecipeType type) {
        return type.getTranslationKey();
    }

    /** Console / Jade status code (see {@link ConsoleWidget}). */
    public int getStatus() {
        if (!isFormed()) return ConsoleWidget.STATUS_OFFLINE;
        if (hasMaintenanceProblems()) return ConsoleWidget.STATUS_MAINTENANCE;
        var logic = getRecipeLogic();
        if (!logic.isWorkingEnabled()) return ConsoleWidget.STATUS_PAUSED;
        if (logic.isWorking()) return ConsoleWidget.STATUS_RUNNING;
        if (usesCoolant() && getCoolantAmount() <= 0) return ConsoleWidget.STATUS_NO_COOLANT;
        if (logic.isWaiting() || getAvailableEUt() < minimumEUt()) return ConsoleWidget.STATUS_NO_POWER;
        return ConsoleWidget.STATUS_IDLE;
    }

    /**
     * What the running recipe makes: "item:&lt;id&gt;" or "fluid:&lt;id&gt;" of its first output, "" when idle.
     */
    public String getCurrentOutput() {
        GTRecipe recipe = getRecipeLogic().getLastRecipe();
        if (recipe == null || !getRecipeLogic().isWorking()) return "";
        for (Content content : recipe.outputs.getOrDefault(ItemRecipeCapability.CAP, List.of())) {
            if (!Contents.item(content).isEmpty()) {
                Identifier id = BuiltInRegistries.ITEM.getKey(Contents.item(content).getItem());
                if (id != null) return "item:" + id;
            }
        }
        for (Content content : recipe.outputs.getOrDefault(FluidRecipeCapability.CAP, List.of())) {
            if (!Contents.fluid(content).isEmpty()) {
                Identifier id = BuiltInRegistries.FLUID.getKey(Contents.fluid(content).getFluid());
                if (id != null) return "fluid:" + id;
            }
        }
        return "";
    }

    /** mB of coolant in all coolant hatches together. */
    public long getCoolantAmount() {
        long amount = 0;
        for (var part : getParts()) {
            if (part instanceof CoolantHatchPartMachine hatch) {
                for (int i = 0; i < hatch.tank.getTanks(); i++) amount += hatch.tank.getFluidInTank(i).getAmount();
            }
        }
        return amount;
    }

    /** The first coolant found in the coolant hatches, or empty. */
    public FluidStack getCoolant() {
        for (var part : getParts()) {
            if (part instanceof CoolantHatchPartMachine hatch) {
                for (int i = 0; i < hatch.tank.getTanks(); i++) {
                    FluidStack stack = hatch.tank.getFluidInTank(i);
                    if (!stack.isEmpty()) return stack;
                }
            }
        }
        return FluidStack.EMPTY;
    }
}
