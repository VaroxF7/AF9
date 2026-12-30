package com.blakebr0.mysticalagriculture.util;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

import java.util.Optional;

public final class FuelHelper {
    public static boolean isFuel(ItemStack stack) {
        return !stack.isEmpty() && stack.has(DataComponents.COOKING_FUEL);
    }

    public static int getBurnTime(Level level, ItemStack stack) {
        if (stack.isEmpty() || !stack.has(DataComponents.COOKING_FUEL)) {
            return 0;
        }
        if (level instanceof ServerLevel serverLevel) {
            var params = new LootParams.Builder(serverLevel).create(LootContextParamSets.EMPTY);
            var context = new LootContext.Builder(params).create(Optional.empty());
            return ResolvableInt.getFromItem(stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, 0);
        }
        return 200;
    }
}
