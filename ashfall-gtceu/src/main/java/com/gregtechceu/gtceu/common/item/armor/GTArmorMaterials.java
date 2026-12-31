package com.gregtechceu.gtceu.common.item.armor;

import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;

import java.util.Map;

public class GTArmorMaterials {

    /** The items replace the texture of this one by their own. */
    public static final ResourceKey<EquipmentAsset> BLANK_ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID,
            GTCEu.id("armor"));

    public static final ArmorMaterial GOGGLES = create(0, 0, 0, 0, 0, 0);
    public static final ArmorMaterial JETPACK = create(0, 0, 0, 0, 0, 0);
    public static final ArmorMaterial BAD_PPE_EQUIPMENT = create(1, 2, 3, 1, 10, 0);
    public static final ArmorMaterial GOOD_PPE_EQUIPMENT = create(2, 5, 6, 2, 10, 0);
    public static final ArmorMaterial HYDRAULIC = create(3, 6, 8, 3, 50, 2);
    public static final ArmorMaterial NANO_MUSCLE = create(4, 8, 12, 4, 50, 4);
    // Note: Quark-Matter Armor exceeds Vanilla's Armor and Toughness limits.
    // We may want to consider Apothic Attributes in the future if other modular tool/gear systems demand it and justify
    // it, this is slightly misleading but suffices for vanilla
    public static final ArmorMaterial QUARK_TECH = create(6, 12, 18, 6, 50, 5);

    @SuppressWarnings("DataFlowIssue")
    private static ArmorMaterial create(int boots, int leggings, int chestplate, int helmet, int enchantability,
                                        float toughness) {
        // these have no durability and can't be repaired, see GTArmorProperties
        return new ArmorMaterial(0, Map.of(ArmorType.BOOTS, boots, ArmorType.LEGGINGS, leggings,
                ArmorType.CHESTPLATE, chestplate, ArmorType.HELMET, helmet), enchantability,
                SoundEvents.ARMOR_EQUIP_GENERIC, toughness, 0.0F, null, BLANK_ASSET);
    }
}
