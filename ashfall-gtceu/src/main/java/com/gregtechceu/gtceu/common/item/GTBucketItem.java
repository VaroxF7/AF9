package com.gregtechceu.gtceu.common.item;

import com.gregtechceu.gtceu.api.item.IDefaultComponents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.Item;
import com.gregtechceu.gtceu.api.fluids.GTFluid;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

import org.jetbrains.annotations.Nullable;

public class GTBucketItem extends BucketItem implements IDefaultComponents {

    public GTBucketItem(Fluid fluid, Properties properties) {
        super(fluid, properties);
    }

    private Component getDescription() {
        return Component.translatable("item.gtceu.bucket", this.content.getDescription());
    }

    @Override
    public Component getName(ItemStack stack) {
        return this.getDescription();
    }

    @Override
    public void addDefaultComponents(Item item, DataComponentMap.Builder components, HolderLookup.Provider registries) {
        IDefaultComponents.setBurnTime(components, content instanceof GTFluid gtFluid ? gtFluid.getBurnTime() : 0);
    }
}
