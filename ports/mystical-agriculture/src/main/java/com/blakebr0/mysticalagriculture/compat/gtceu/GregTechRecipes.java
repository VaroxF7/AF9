package com.blakebr0.mysticalagriculture.compat.gtceu;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.api.crop.Crop;
import com.blakebr0.mysticalagriculture.init.ModBlocks;
import com.blakebr0.mysticalagriculture.init.ModItems;
import com.blakebr0.mysticalagriculture.registry.CropRegistry;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

/** Recipes that only exist with GregTech. Runs on every data load, after this mod's own recipes. */
final class GregTechRecipes {
    private static final int BED_EUT = 512;
    private static final int BED_TICKS = 1200;

    /** Essence of a run by crop tier; a tier past the end gives the last entry. */
    private static final int[] ESSENCE = { 16, 16, 12, 10, 8, 6, 4 };

    /**
     * Where the recipe types of the bed are registered. The recipes below find them by id, so the machine can move to
     * another mod: only this line changes. Without the bed there are no bed recipes.
     */
    private static final String BED_NAMESPACE = MysticalAgriculture.MOD_ID;

    private GregTechRecipes() {
    }

    static void init(RecipeOutput output) {
        controller(output);
        essences(output);
        ores(output);
        bedEssence(output);
        bedCrops(output);
    }

    private static void controller(RecipeOutput output) {
        VanillaRecipeHelper.addShapedRecipe(output, true, MysticalAgriculture.resource("agri_sim"),
                GregTechCompat.AGRI_SIM.asStack(), "PCP", "GHG", "MSM",
                'P', new MaterialEntry(TagPrefix.plate, GTMaterials.Titanium),
                'C', CustomTags.EV_CIRCUITS,
                'G', GTBlocks.CASING_TEMPERED_GLASS.asStack(),
                'H', GTMachines.HULL[GTValues.EV].asStack(),
                'M', GTItems.ELECTRIC_PUMP_EV.asStack(),
                'S', new ItemStack(ModBlocks.TERTIUM_FARMLAND.get()));
    }

    /**
     * Essence of the crops whose tags differ in GregTech, and of those this mod has no recipe for. A metal that
     * needs the blast furnace comes as dust, so the crop does not skip the furnace.
     */
    private static void essences(RecipeOutput output) {
        ring(output, "aluminum", TagPrefix.dust, GTMaterials.Aluminium, 8);
        ring(output, "graphite", TagPrefix.dust, GTMaterials.Graphite, 5);
        ring(output, "cobalt", TagPrefix.ingot, GTMaterials.Cobalt, 3);
        ring(output, "uranium", TagPrefix.ingot, GTMaterials.Uranium238, 2);
        ring(output, "titanium", TagPrefix.dust, GTMaterials.Titanium, 2);
        ring(output, "tungsten", TagPrefix.dust, GTMaterials.Tungsten, 2);
        ring(output, "chromium", TagPrefix.dust, GTMaterials.Chromium, 2);
        ring(output, "constantan", TagPrefix.ingot, GTMaterials.Cupronickel, 4);
        ring(output, "peridot", TagPrefix.gem, GTMaterials.Olivine, 6);
        row(output, "rubber", TagPrefix.ingot, GTMaterials.Rubber, 8);
        row(output, "silicon", TagPrefix.dust, GTMaterials.Silicon, 8);
    }

    private static void ring(RecipeOutput output, String crop, Holder<TagPrefix> prefix, Holder<Material> material, int count) {
        essence(output, crop, prefix, material, count, "EEE", "E E", "EEE");
    }

    private static void row(RecipeOutput output, String crop, Holder<TagPrefix> prefix, Holder<Material> material, int count) {
        essence(output, crop, prefix, material, count, "EEE");
    }

    private static void essence(RecipeOutput output, String name, Holder<TagPrefix> prefix, Holder<Material> material, int count, String... pattern) {
        var crop = CropRegistry.getInstance().getCropByName(name);
        if (crop == null || !crop.isEnabled())
            return;

        var recipe = new Object[pattern.length + 2];
        System.arraycopy(pattern, 0, recipe, 0, pattern.length);
        recipe[pattern.length] = 'E';
        recipe[pattern.length + 1] = new ItemStack(crop.getEssenceItem());

        VanillaRecipeHelper.addShapedRecipe(output, MysticalAgriculture.resource("essence/gtceu/" + name),
                ChemicalHelper.get(prefix, material, count), recipe);
    }

    /** The ores of this mod in the macerator: a bit more than twice what mining them gives on average. */
    private static void ores(RecipeOutput output) {
        ore(output, "inferium", ModBlocks.INFERIUM_ORE.get(), ModItems.INFERIUM_ESSENCE.get(), 6);
        ore(output, "deepslate_inferium", ModBlocks.DEEPSLATE_INFERIUM_ORE.get(), ModItems.INFERIUM_ESSENCE.get(), 6);
        ore(output, "prosperity", ModBlocks.PROSPERITY_ORE.get(), ModItems.PROSPERITY_SHARD.get(), 5);
        ore(output, "deepslate_prosperity", ModBlocks.DEEPSLATE_PROSPERITY_ORE.get(), ModItems.PROSPERITY_SHARD.get(), 5);
        ore(output, "soulium", ModBlocks.SOULIUM_ORE.get(), ModItems.SOULIUM_DUST.get(), 4);
    }

    private static void ore(RecipeOutput output, String name, ItemLike ore, ItemLike result, int count) {
        GTRecipeTypes.MACERATOR_RECIPES.recipeBuilder(MysticalAgriculture.resource("macerate_" + name + "_ore"))
                .inputItems(ore)
                .outputItems(result, count)
                .duration(400)
                .EUt(2)
                .save(output);
    }

    /** One bed recipe for every crop that is switched on, also those other mods add. */
    private static void bedEssence(RecipeOutput output) {
        for (var crop : CropRegistry.getInstance().getCrops()) {
            if (!crop.isEnabled() || crop.getSeedsItem() == null || crop.getEssenceItem() == null)
                continue;

            var tier = tierOf(crop);
            var id = crop.getModId().equals(MysticalAgriculture.MOD_ID) ? crop.getName() : crop.getModId() + "_" + crop.getName();
            var count = ESSENCE[Math.min(tier, ESSENCE.length - 1)];

            bed(output, typeOf(tier), "agri/essence/" + id, crop.getSeedsItem(), crop.getEssenceItem(), count, 250 * (tier + 1));
        }
    }

    /** 0 for the elemental crops, which count as tier 1 in {@code getValue}. */
    private static int tierOf(Crop crop) {
        return crop.getTier().getId().getPath().equals("elemental") ? 0 : Math.max(1, crop.getTier().getValue());
    }

    private static String typeOf(int tier) {
        return switch (tier) {
            case 0, 1 -> "agri_sim_elemental";
            case 2 -> "agri_sim_tier2";
            case 3 -> "agri_sim_tier3";
            case 4 -> "agri_sim_tier4";
            default -> "agri_sim_tier5";
        };
    }

    /** The other seeds: {@link BedCrops}, as far as their mods are installed. */
    private static void bedCrops(RecipeOutput output) {
        for (var entry : BedCrops.ALL) {
            var seed = item(entry.seed());
            var result = item(entry.result());
            if (seed == null || result == null)
                continue;

            bed(output, "agri_sim_crops", "agri/crop/" + entry.seed().replace(':', '_'), seed, result, entry.count(), 500);
        }
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(name)).orElse(null);
    }

    private static void bed(RecipeOutput output, String type, String path, Item seed, Item result, int count, int water) {
        if (!(BuiltInRegistries.RECIPE_TYPE.getValue(Identifier.fromNamespaceAndPath(BED_NAMESPACE, type)) instanceof GTRecipeType recipes))
            return;

        recipes.recipeBuilder(MysticalAgriculture.resource(path))
                .notConsumable(seed)
                .inputFluids(new FluidStack(Fluids.WATER, water))
                .outputItems(result, count)
                .addData(AgriSimMachine.SEED, BuiltInRegistries.ITEM.getKey(seed).toString())
                .duration(BED_TICKS)
                .EUt(BED_EUT)
                .save(output);
    }
}
