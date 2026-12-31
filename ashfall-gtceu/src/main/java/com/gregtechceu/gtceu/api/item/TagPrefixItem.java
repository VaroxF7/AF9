package com.gregtechceu.gtceu.api.item;

import java.util.function.Consumer;
import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.DustProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.item.armor.ArmorComponentItem;
import com.gregtechceu.gtceu.api.item.armor.ModularArmorItem;
import com.gregtechceu.gtceu.client.model.runtimegen.TagPrefixItemModelGenerator;
import com.gregtechceu.gtceu.common.data.GTDamageTypes;

import com.tterrag.registrate.client.ItemColor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import org.jetbrains.annotations.Nullable;

import java.util.List;

public class TagPrefixItem extends Item implements IDefaultComponents {

    public final TagPrefix tagPrefix;
    public final Material material;

    public TagPrefixItem(Properties properties, TagPrefix tagPrefix, Material material) {
        super(properties);
        this.tagPrefix = tagPrefix;
        this.material = material;
        if (GTCEu.isClientSide()) {
            TagPrefixItemModelGenerator.add(this, tagPrefix.materialIconType(), material.getMaterialIconSet());
        }
    }

    @Override
    public void addDefaultComponents(Item item, DataComponentMap.Builder components, HolderLookup.Provider registries) {
        IDefaultComponents.setBurnTime(components, getItemBurnTime());
    }

    @OnlyIn(Dist.CLIENT)
    public static ItemColor tintColor(Material material) {
        return (itemStack, index) -> material.getLayerARGB(index);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag isAdvanced) {
        if (this.tagPrefix.tooltip() != null) {
            List<Component> tooltipComponents = new ArrayList<>();
            this.tagPrefix.tooltip().accept(material, tooltipComponents);
            tooltipComponents.forEach(tooltip);
        }
    }

    public Component getDescription() {
        return tagPrefix.getLocalizedName(material);
    }

    @Override
    public Component getName(ItemStack stack) {
        return getDescription();
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
        if (entity instanceof LivingEntity livingEntity) {
            if (livingEntity.tickCount % 20 == 0) {
                if (tagPrefix != TagPrefix.ingotHot.value() || !material.hasProperty(PropertyKey.BLAST))
                    return;

                float heatDamage = ((material.getBlastTemperature() - 1750) / 1000.0F) + 2;
                ItemStack armor = livingEntity.getItemBySlot(EquipmentSlot.CHEST);
                if (armor.getItem() instanceof ModularArmorItem modularArmor) {
                    heatDamage *= modularArmor.getHeatResistance();
                } else if (!armor.isEmpty() && armor.getItem() instanceof ArmorComponentItem armorItem &&
                        armorItem.getArmorLogic() != null) {
                            heatDamage *= armorItem.getArmorLogic().getHeatResistance();
                        }
                if (heatDamage > 0.0) {
                    livingEntity.hurtServer(level, level.damageSources().source(GTDamageTypes.HEAT), heatDamage);
                } else if (heatDamage < 0.0) {
                    livingEntity.hurtServer(level, livingEntity.damageSources().freeze(), -heatDamage);
                }
            }
        }
    }

    public int getItemBurnTime() {
        DustProperty property = material.getProperty(PropertyKey.DUST);
        if (property != null)
            return (int) (property.getBurnTime() * tagPrefix.getMaterialAmount(material) / GTValues.M);
        return 0;
    }

    // TODO BEACON PAYMENT
}
