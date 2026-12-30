package com.dtteam.dynamictrees.loot.entry;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.SingleEntryContainerBase;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * @author Harley O'Connor
 */
public final class WeightedItemLootPoolEntry extends SingleEntryContainerBase {

    public static final MapCodec<WeightedItemLootPoolEntry> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance
                    .group(WeightedList.codec(BuiltInRegistries.ITEM.holderByNameCodec()).fieldOf("items").forGetter(c->c.items))
                    .and(uniformFields(instance))
                    .apply(instance, WeightedItemLootPoolEntry::new));

    private final WeightedList<Holder<Item>> items;

    public WeightedItemLootPoolEntry(WeightedList<Holder<Item>> items, int weight, int quality,
                                     Optional<Holder<LootItemCondition>> condition,
                                     Optional<Holder<LootItemFunction>> modifier) {
        super(weight, quality, condition, modifier);
        this.items = items;
    }

    @Override
    public MapCodec<? extends SingleEntryContainerBase> codec() {
        return CODEC;
    }

    @Override
    protected void createItemStack(Consumer<ItemStack> stackConsumer, LootContext lootContext) {
        items.getRandom(lootContext.getRandom()).ifPresent(item -> stackConsumer.accept(new ItemStack(item)));
    }

}
