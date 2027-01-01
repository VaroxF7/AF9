package com.ashfall.core.recipes;

import com.ashfall.core.startup.AshfallRecipeTypes;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;

import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Edits of GregTech's own recipes that the KubeJS scripts made with {@code forEachRecipe}: they add, change or replace
 * an ingredient. They run when all recipes are there ({@link Removals#transform}), after the removals.
 */
public final class Patches {

    private static final Logger LOGGER = LogManager.getLogger("Ashfall/Patches");

    private Patches() {}

    public static void register() {
        Removals.transform(Patches::chipUses);
        Removals.transform(Patches::circuitEtching);
        Removals.transform(Patches::circuitLapis);
        Removals.transform(Patches::neutroniumFusion);
        Removals.transform(Patches::chargedImplosion);
    }

    /** A copy of a recipe to change, under an id of its own. */
    private static GTRecipe copy(GTRecipe recipe, Identifier id) {
        GTRecipe copy = new GTRecipeBuilder(recipe, recipe.recipeType).build();
        copy.setId(id);
        return copy;
    }

    private static boolean isItem(Content content, Predicate<String> id) {
        return ItemRecipeCapability.CAP.of(content.content()).ingredient().items()
                .anyMatch(item -> id.test(item.getRegisteredName()));
    }

    private static boolean isFluid(Content content, Predicate<String> id) {
        return FluidRecipeCapability.CAP.of(content.content()).ingredient().fluids().stream()
                .anyMatch(fluid -> id.test(fluid.getRegisteredName()));
    }

    /** Replaces the first input that fits; false when none does. */
    private static boolean swap(GTRecipe recipe, RecipeCapability<?> capability, Predicate<Content> which, Content by) {
        List<Content> contents = new ArrayList<>(recipe.inputs.getOrDefault(capability, List.of()));
        for (int i = 0; i < contents.size(); i++) {
            if (!which.test(contents.get(i))) continue;
            contents.set(i, by);
            recipe.inputs.put(capability, contents);
            return true;
        }
        return false;
    }

    /** A fluid in place of the one that fits, as much of it and with the same chance. */
    private static boolean swapFluid(GTRecipe recipe, Predicate<String> which, String fluid) {
        for (Content content : recipe.inputs.getOrDefault(FluidRecipeCapability.CAP, List.of())) {
            if (!isFluid(content, which)) continue;
            FluidStack by = Dsl.fluid(fluid, FluidRecipeCapability.CAP.of(content.content()).amount());
            if (by.isEmpty()) return false;
            return swap(recipe, FluidRecipeCapability.CAP, c -> c == content,
                    new Content(SizedFluidIngredient.of(by.getFluid(), by.getAmount()), content.chance(), content.maxChance()));
        }
        return false;
    }

    // ---- chip_uses.js: the chips join the recipes of GT's machines as one more input ----

    private static final String[][] CHIP_INPUTS = {
            { "gtceu:assembler/cover_machine_controller", "ashfall:mcu_chip" },
            { "gtceu:assembler/cover_activity_detector", "ashfall:mcu_chip" },
            { "gtceu:assembler/cover_item_detector", "ashfall:mcu_chip" },
            { "gtceu:assembler/cover_fluid_detector", "ashfall:mcu_chip" },
            { "gtceu:assembler/ev_large_miner", "2x ashfall:asic_chip" },
            { "gtceu:assembler/iv_large_miner", "4x ashfall:asic_chip" },
            { "gtceu:assembler/luv_large_miner", "8x ashfall:asic_chip" },
            { "gtceu:assembler/hv_fluid_drilling_rig", "2x ashfall:asic_chip" },
            { "gtceu:assembler/ev_fluid_drilling_rig", "4x ashfall:asic_chip" },
            { "gtceu:assembly_line/sensor_luv", "2x ashfall:vpu_chip" },
            { "gtceu:assembler/hpca_advanced_computation_component", "4x ashfall:tpu_chip" },
    };

    private static void chipUses(Removals.Recipes recipes) {
        for (String[] target : CHIP_INPUTS) {
            GTRecipe recipe = recipes.gt(target[0]);
            Content chip = Dsl.itemInput(target[1]);
            if (recipe == null || chip == null) {
                LOGGER.warn("{} does not get its {}", target[0], target[1]);
                continue;
            }
            GTRecipe changed = copy(recipe, recipe.getId());
            List<Content> items = new ArrayList<>(changed.inputs.getOrDefault(ItemRecipeCapability.CAP, List.of()));
            items.add(chip);
            changed.inputs.put(ItemRecipeCapability.CAP, items);
            recipes.put(changed);
        }
    }

    // ---- circuit_etching.js: the persulfate board recipes get the new etchant ----

    private static void circuitEtching(Removals.Recipes recipes) {
        for (String board : new String[] { "plastic", "advanced", "extreme", "elite", "wetware" }) {
            GTRecipe recipe = recipes.gt("gtceu:chemical_reactor/" + board + "_circuit_board_persulfate");
            if (recipe == null) continue;
            GTRecipe changed = copy(recipe, Identifier.parse("ashfall:chemical_reactor/" + board + "_circuit_board_redstone_etching"));
            if (swapFluid(changed, "gtceu:sodium_persulfate"::equals, "gtceu:redstone_tri_p_toluenesulfonate")) {
                recipes.remove(recipe.getId());
                recipes.put(changed);
            } else {
                LOGGER.warn("{} keeps its etchant", recipe.getId());
            }
        }
    }

    // ---- the lapis route of the plastic circuit board: Lapis Butene-II-Sulfonate for iron(III) chloride, annealed bronze foil for copper ----

    /**
     * GT etches the plastic circuit board in sodium persulfate (which {@link #circuitEtching} replaces) or in iron(III)
     * chloride. The pack's counterpart of the iron(III) chloride is Lapis Butene-II-Sulfonate, and the board's foil is
     * annealed bronze: that recipe becomes {@code ashfall:chemical_reactor/plastic_circuit_board_lapis}, GT's iron(III)
     * chloride one is gone. (Docs: lapis-sulfonate.md.)
     */
    private static void circuitLapis(Removals.Recipes recipes) {
        GTRecipe recipe = recipes.gt("gtceu:chemical_reactor/plastic_circuit_board_iron3");
        if (recipe == null) return;
        GTRecipe changed = copy(recipe, Identifier.parse("ashfall:chemical_reactor/plastic_circuit_board_lapis"));
        int foils = changed.inputs.getOrDefault(ItemRecipeCapability.CAP, List.of()).stream()
                .filter(content -> isItem(content, "gtceu:copper_foil"::equals))
                .mapToInt(content -> ItemRecipeCapability.CAP.of(content.content()).count()).findFirst().orElse(0);
        Content foil = foils == 0 ? null : Dsl.itemInput(foils + "x gtceu:annealed_bronze_foil");
        if (foil != null && swap(changed, ItemRecipeCapability.CAP, content -> isItem(content, "gtceu:copper_foil"::equals), foil) &&
                swapFluid(changed, id -> id.contains("iron_iii_chloride"), "gtceu:lapis_butene_ii_sulfonate")) {
            recipes.remove(recipe.getId());
            recipes.put(changed);
        } else {
            LOGGER.warn("{} stays as it is", recipe.getId());
        }
    }

    // ---- planetary_satellite.js: neutronium comes from the satellite, so every fusion recipe for it goes ----

    private static void neutroniumFusion(Removals.Recipes recipes) {
        for (String type : new String[] { "gtceu:fusion_reactor", "gtceu:mega_fusion_reactor" }) {
            for (Identifier id : recipes.ofType(type)) {
                GTRecipe recipe = recipes.gt(id.toString());
                if (recipe.outputs.getOrDefault(FluidRecipeCapability.CAP, List.of()).stream()
                        .anyMatch(content -> isFluid(content, fluid -> fluid.contains("neutronium")))) {
                    recipes.remove(id);
                }
            }
        }
    }

    // ---- electric_implosion.js: every other implosion recipe also exists as a charged one, without the explosive ----

    private static final int BURST_EU = 200000;
    private static final Pattern EXPLOSIVE = Pattern.compile("dynamite|industrial_tnt|minecraft:tnt|powderbarrel");

    private static void chargedImplosion(Removals.Recipes recipes) {
        Set<String> seen = new HashSet<>();
        for (Identifier id : recipes.ofType("gtceu:implosion_compressor")) {
            if (id.getNamespace().equals("ashfall")) continue;
            GTRecipe recipe = recipes.gt(id.toString());
            List<Content> items = recipe.inputs.getOrDefault(ItemRecipeCapability.CAP, List.of());
            List<Content> kept = items.stream().filter(content -> !isItem(content, name -> EXPLOSIVE.matcher(name).find())).toList();
            if (kept.isEmpty() || kept.size() == items.size()) continue;
            if (!seen.add(names(kept) + ">" + names(recipe.outputs.getOrDefault(ItemRecipeCapability.CAP, List.of())))) continue;
            GTRecipeBuilder charged = new GTRecipeBuilder(recipe, AshfallRecipeTypes.get("charged_implosion"));
            charged.recipeCategory = charged.recipeType.getCategory();
            charged.input.put(ItemRecipeCapability.CAP, new ArrayList<>(kept));
            GTRecipe made = charged.addData("burst_eu", BURST_EU).build();
            made.setId(Identifier.parse("ashfall:implosion_charged/" + id.toString().replaceFirst(":", "/")));
            recipes.put(made);
        }
    }

    /** What the contents are, for telling recipes apart. */
    private static String names(List<Content> contents) {
        StringBuilder names = new StringBuilder();
        for (Content content : contents) {
            SizedIngredient ingredient = ItemRecipeCapability.CAP.of(content.content());
            names.append(ingredient.count()).append("x ");
            ingredient.ingredient().items().forEach(item -> names.append(item.getRegisteredName()).append('|'));
            names.append(content.chance()).append(' ');
        }
        return names.toString();
    }
}
