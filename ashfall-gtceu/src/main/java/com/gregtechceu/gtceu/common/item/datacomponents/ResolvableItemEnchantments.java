package com.gregtechceu.gtceu.common.item.datacomponents;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipProvider;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Enchantments an item comes with. Unlike {@link ItemEnchantments} these are known by their ids, because items are made
 * before enchantments are loaded.
 */
public final class ResolvableItemEnchantments implements TooltipProvider {

    public static final ResolvableItemEnchantments EMPTY = new ResolvableItemEnchantments(Map.of());

    // spotless:off
    public static final Codec<ResolvableItemEnchantments> CODEC = Codec
            .unboundedMap(ResourceKey.codec(Registries.ENCHANTMENT), Codec.intRange(0, 255))
            .xmap(ResolvableItemEnchantments::new, enchantments -> enchantments.enchantments);
    public static final StreamCodec<FriendlyByteBuf, ResolvableItemEnchantments> STREAM_CODEC = ByteBufCodecs
            .<FriendlyByteBuf, ResourceKey<Enchantment>, Integer, Map<ResourceKey<Enchantment>, Integer>>map(
                    Object2IntLinkedOpenHashMap::new, ResourceKey.streamCodec(Registries.ENCHANTMENT), ByteBufCodecs.VAR_INT)
            .map(ResolvableItemEnchantments::new, enchantments -> enchantments.enchantments);
    // spotless:on

    private final Object2IntMap<ResourceKey<Enchantment>> enchantments;

    private ResolvableItemEnchantments(Map<ResourceKey<Enchantment>, Integer> enchantments) {
        this.enchantments = new Object2IntLinkedOpenHashMap<>(enchantments);
    }

    public int getLevel(ResourceKey<Enchantment> enchantment) {
        return this.enchantments.getInt(enchantment);
    }

    public int size() {
        return this.enchantments.size();
    }

    public boolean isEmpty() {
        return this.enchantments.isEmpty();
    }

    @Override
    public void addToTooltip(Item.TooltipContext context, Consumer<Component> tooltipAdder, TooltipFlag tooltipFlag,
                             DataComponentGetter components) {
        HolderLookup.Provider registries = context.registries();
        if (registries == null) return;
        ItemEnchantments resolved = resolve(registries);
        HolderSet<Enchantment> tooltipOrder = getTooltipOrderOrEmpty(registries);

        for (Holder<Enchantment> enchantment : tooltipOrder) {
            int level = resolved.getLevel(enchantment);
            if (level > 0) tooltipAdder.accept(Enchantment.getFullname(enchantment, level));
        }
        for (var entry : resolved.entrySet()) {
            if (!tooltipOrder.contains(entry.getKey())) {
                tooltipAdder.accept(Enchantment.getFullname(entry.getKey(), entry.getIntValue()));
            }
        }
    }

    private static HolderSet<Enchantment> getTooltipOrderOrEmpty(HolderLookup.Provider registries) {
        var tag = registries.lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.TOOLTIP_ORDER);
        return tag.isPresent() ? tag.get() : HolderSet.empty();
    }

    public ItemEnchantments resolve(HolderLookup.Provider registries) {
        return resolve(registries.lookupOrThrow(Registries.ENCHANTMENT));
    }

    public ItemEnchantments resolve(HolderLookup.RegistryLookup<Enchantment> registry) {
        ItemEnchantments.Mutable resolved = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        this.enchantments.forEach((key, level) -> registry.get(key).ifPresent(e -> resolved.set(e, level)));
        return resolved.toImmutable();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResolvableItemEnchantments resolvable &&
                this.enchantments.equals(resolvable.enchantments);
    }

    @Override
    public int hashCode() {
        return this.enchantments.hashCode();
    }

    @Override
    public String toString() {
        return "ResolvableItemEnchantments" + this.enchantments;
    }

    public static class Mutable {

        private final Object2IntLinkedOpenHashMap<ResourceKey<Enchantment>> enchantments = new Object2IntLinkedOpenHashMap<>();

        public void upgrade(ResourceKey<Enchantment> enchantment, int level) {
            if (level > 0) this.enchantments.mergeInt(enchantment, Math.min(level, 255), Math::max);
        }

        public ResolvableItemEnchantments toImmutable() {
            return new ResolvableItemEnchantments(this.enchantments);
        }
    }
}
