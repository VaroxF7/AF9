package com.ashfall.core.startup;

import com.ashfall.core.blast.BouleMelting;
import com.ashfall.core.fab.FabModes;
import com.ashfall.core.fab.FabRecipeInfo;
import com.ashfall.core.fab.SpoolingMode;
import com.ashfall.core.litho.LithoMode;
import com.ashfall.core.machine.LithoMachine;
import com.ashfall.core.machine.PlasmaForgeMachine;

import com.gregtechceu.gtceu.api.GTValues;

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
        RecipeLines.with("me_assembler", type -> RecipeLines.add(type, "ashfall.me_fabricator.recipe_hint"));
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
}
