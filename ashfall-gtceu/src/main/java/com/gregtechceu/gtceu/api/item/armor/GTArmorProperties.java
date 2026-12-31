package com.gregtechceu.gtceu.api.item.armor;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.Equippable;

import org.jetbrains.annotations.Nullable;

import static net.minecraft.core.component.DataComponents.EQUIPPABLE;

public final class GTArmorProperties {

    private GTArmorProperties() {}

    /** Like {@link Item.Properties#humanoidArmor}, but the armor doesn't need to have a durability or be repairable. */
    public static Item.Properties armor(Item.Properties properties, ArmorMaterial material, ArmorType type) {
        properties.stacksTo(1)
                .attributes(material.createAttributes(type))
                .component(EQUIPPABLE, Equippable.builder(type.getSlot())
                        .setEquipSound(material.equipSound())
                        .setAsset(material.assetId())
                        .build());
        if (material.enchantmentValue() > 0) properties.enchantable(material.enchantmentValue());
        if (repairIngredient(material) != null) properties.repairable(material.repairIngredient());
        if (material.durability() > 0) properties.durability(type.getDurability(material.durability()));
        return properties;
    }

    /** Whether the stack is worn as a helmet, chestplate, leggings or boots. */
    public static boolean isArmor(ItemStack stack) {
        Equippable equippable = stack.get(EQUIPPABLE);
        return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    @SuppressWarnings("ConstantValue")
    private static net.minecraft.tags.@Nullable TagKey<Item> repairIngredient(ArmorMaterial material) {
        return material.repairIngredient();
    }
}
