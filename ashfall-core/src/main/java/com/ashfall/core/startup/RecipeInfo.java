package com.ashfall.core.startup;

import com.ashfall.core.common.Contents;
import com.ashfall.core.machine.StagedAssemblyMachine;
import com.ashfall.core.staged.StagedRecipeData;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.gui.GTRecipeViewerWidget;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;

import brachy.modularui.api.drawable.Text;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

import com.ashfall.core.blast.BouleMelting;
import com.ashfall.core.fab.FabModes;
import com.ashfall.core.fab.FabRecipeInfo;
import com.ashfall.core.fab.SpoolingMode;
import com.ashfall.core.litho.LithoMode;
import com.ashfall.core.machine.LithoMachine;
import com.ashfall.core.machine.PlasmaForgeMachine;

import com.gregtechceu.gtceu.api.GTValues;

import com.ashfall.core.elevator.SpaceMissionMachine;
import net.minecraft.network.chat.Component;

/** Common setup, when every registry is filled: the modes added to GregTech's machines and the lines under the recipes. */
public final class RecipeInfo {

    private RecipeInfo() {}

    public static void install() {
        FabModes.install();
        SpoolingMode.install();
        BouleMelting.install();
        FabRecipeInfo.register();
        RecipeLines.with("sanguinite_hearth", type -> {
            RecipeLines.add(type, data -> Component.translatable("ashfall.recipe.hearth_temperature", data.getIntOr("ebf_temp", 0)));
            RecipeLines.add(type, data -> RecipeLines.coil("ashfall.recipe.hearth_coil", data.getIntOr("ebf_temp", 0)));
            RecipeLines.add(type, "ashfall.recipe.hearth_heating");
        });
        RecipeLines.with("plasma_forge", type -> {
            RecipeLines.add(type, "ashfall.recipe.forge_field");
            RecipeLines.add(type, "ashfall.recipe.forge_stabilisers");
            // the field heat the recipe needs, Kelvin (modules: the Superheating Element makes the field ten times hotter)
            RecipeLines.add(type, data -> data.contains(PlasmaForgeMachine.FORGE_HEAT_KEY) ?
                    Component.translatable("ashfall.recipe.forge_heat", String.format("%,d",
                            data.getIntOr(PlasmaForgeMachine.FORGE_HEAT_KEY, 0))) : null);
        });
        RecipeLines.with(StagedAssemblyMachine.RECIPE_TYPE, type -> {
            RecipeLines.add(type, "ashfall.recipe.staged.hint");
            type.getUiLayout().getRecipeUIModifiers().add(RecipeInfo::stagedSteps);
        });
        RecipeLines.with("me_assembler", type -> RecipeLines.add(type, "ashfall.me_fabricator.recipe_hint"));
        // which asteroid, how much and its ores: the recipe itself has no outputs, they are drawn when the drone is back
        RecipeLines.with("space_mining", type -> {
            RecipeLines.addFor(type, recipe -> {
                int[] stacks = SpaceMissionMachine.stacksOf(recipe);
                return Component.translatable("ashfall.recipe.space_mining.stack_range", stacks[0], stacks[1]);
            });
            RecipeLines.addOutputs(type, SpaceMissionMachine::oresOf);
        });
        RecipeLines.with("space_mining", type -> RecipeLines.add(type,
                data -> Component.translatable("ashfall.recipe.space_mining.module", data.getIntOr("ashfall_module", 0))));
        for (LithoMode mode : LithoMode.values()) RecipeLines.with(mode.recipeTypeId(), type -> {
            Component light = Component.translatable("ashfall.litho.light." + mode.light);
            RecipeLines.add(type, data -> switch (mode.machine) {
                case ORBITAL -> Component.translatable(mode.mk2Only() ? "ashfall.recipe.litho_tier_t2" : "ashfall.recipe.litho_tier_t1");
                case SCANNER -> Component.translatable("ashfall.recipe.litho_node_scanner", mode.nodeNm, light, mode.level());
                // the node the recipe prints, in the colour of its substrate's voltage tier (350 nm: MV blue)
                default -> Component.literal(GTValues.VNF[mode.hatchTier].substring(0, 2))
                        .append(Component.translatable("ashfall.recipe.litho_node_line", mode.nodeNm));
            });
            if (mode.computation() > 0) {
                RecipeLines.add(type, data -> Component.translatable("ashfall.recipe.litho_cwu_total",
                        data.getIntOr(LithoMachine.TOTAL_CWU_TAG, 0)));
            }
        });
    }

    /** A line for every step of a staged recipe: its time and how many inputs it takes; pointed at, which. */
    private static void stagedSteps(GTRecipe recipe, GTRecipeViewerWidget widget) {
        List<Content> items = recipe.getInputContents(ItemRecipeCapability.CAP), fluids = recipe.getInputContents(FluidRecipeCapability.CAP);
        int number = 0;
        for (StagedRecipeData.Step step : StagedRecipeData.read(recipe.data).steps()) {
            List<Component> inputs = new ArrayList<>();
            for (int i : step.items()) {
                var stacks = i < items.size() ? Contents.items(items.get(i)) : new ItemStack[0];
                if (stacks.length > 0) inputs.add(Component.literal(stacks[0].getCount() + "x ").append(stacks[0].getHoverName()));
            }
            for (int i : step.fluids()) {
                var stacks = i < fluids.size() ? Contents.fluids(fluids.get(i)) : new FluidStack[0];
                if (stacks.length > 0) inputs.add(Component.literal(stacks[0].getAmount() + " mB ").append(stacks[0].getHoverName()));
            }
            widget.textComponents.child(Text.of(Component.translatable("ashfall.recipe.staged.line", ++number,
                    FormattingUtil.formatNumbers(step.duration() / 20.0), inputs.size())).asWidget()
                    .tooltip(tooltip -> inputs.forEach(tooltip::addLine)));
        }
    }
}
