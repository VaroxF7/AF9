package com.gregtechceu.gtceu.api.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

import org.jetbrains.annotations.ApiStatus;

import static net.minecraft.core.component.DataComponents.COOKING_FUEL;

/**
 * Implemented by an item, or by a part of a {@link ComponentItem}, which decides about some default data components when
 * they are made. That happens once everything is registered, unlike the properties of an item.
 */
public interface IDefaultComponents {

    void addDefaultComponents(Item item, DataComponentMap.Builder components, HolderLookup.Provider registries);

    /** Makes the item burn in a furnace for some ticks. */
    static void setBurnTime(DataComponentMap.Builder components, int burnTime) {
        if (burnTime > 0) {
            components.set(COOKING_FUEL,
                    new CookingFuel(new ResolvableInt.Constant(burnTime), new ResolvableFloat.Constant(1.0F)));
        }
    }

    @ApiStatus.Internal
    static void modifyDefaultComponents(ModifyDefaultComponentsEvent event) {
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof IDefaultComponents self) {
                event.modify(item, (components, registries, i) -> self.addDefaultComponents(i, components, registries));
            }
            if (item instanceof IComponentItem componentItem) {
                for (var part : componentItem.getComponents()) {
                    if (part instanceof IDefaultComponents self) {
                        event.modify(item,
                                (components, registries, i) -> self.addDefaultComponents(i, components, registries));
                    }
                }
            }
        }
    }
}
