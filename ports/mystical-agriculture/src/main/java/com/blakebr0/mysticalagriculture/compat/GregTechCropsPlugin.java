package com.blakebr0.mysticalagriculture.compat;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.api.IMysticalAgriculturePlugin;
import com.blakebr0.mysticalagriculture.api.MysticalAgriculturePlugin;
import com.blakebr0.mysticalagriculture.api.crop.Crop;
import com.blakebr0.mysticalagriculture.api.crop.CropModels;
import com.blakebr0.mysticalagriculture.api.crop.CropTier;
import com.blakebr0.mysticalagriculture.api.crop.CropType;
import com.blakebr0.mysticalagriculture.api.lib.LazyIngredient;
import com.blakebr0.mysticalagriculture.api.registry.ICropRegistry;
import net.neoforged.fml.ModList;

/**
 * Ashfall: the crops GregTech needs. Touches no GregTech class, so it is safe to load without that mod.
 */
@MysticalAgriculturePlugin
public final class GregTechCropsPlugin implements IMysticalAgriculturePlugin {
    public static final String GREGTECH = "gtceu";

    @Override
    public void onRegisterCrops(ICropRegistry registry) {
        if (!isGregTechLoaded())
            return;

        // the three metals Mystical Agriculture had on 1.20.1 and dropped since, in their old tier
        registry.register(metal("titanium", 0xED8EEA));
        registry.register(metal("tungsten", 0x5A5850));
        registry.register(metal("chromium", 0xF3E0EA));
    }

    @Override
    public void onPostRegisterCrops(ICropRegistry registry) {
        if (!isGregTechLoaded())
            return;

        // GregTech spells or shapes these materials differently than the tags the crops ask for
        setMaterial(registry, "aluminum", "c:ingots/aluminium");
        setMaterial(registry, "rubber", "c:ingots/rubber");
        setMaterial(registry, "silicon", "c:ingots/silicon");
        setMaterial(registry, "graphite", "c:dusts/graphite");
        setMaterial(registry, "uranium", "c:ingots/uranium_238");
        setMaterial(registry, "constantan", "c:ingots/cupronickel");
        setMaterial(registry, "peridot", "c:gems/olivine");

        // off without Tinkers' Construct, but GregTech has cobalt too
        var cobalt = registry.getCropByName("cobalt");
        if (cobalt != null) cobalt.setEnabled(true);
    }

    public static boolean isGregTechLoaded() {
        return ModList.get().isLoaded(GREGTECH);
    }

    private static Crop metal(String name, int color) {
        var models = new CropModels(CropModels.FLOWER_INGOT_BLANK, CropModels.ESSENCE_INGOT_BLANK);
        return new Crop(MysticalAgriculture.resource(name), CropTier.FOUR, CropType.RESOURCE, models, color, LazyIngredient.tag("c:ingots/" + name));
    }

    private static void setMaterial(ICropRegistry registry, String crop, String tag) {
        var entry = registry.getCropByName(crop);
        if (entry != null) entry.setCraftingMaterial(LazyIngredient.tag(tag));
    }
}
