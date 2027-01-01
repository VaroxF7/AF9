package com.ashfall.core.registry;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.space.AshfallSpace;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Ashfall creative tab: everything the pack adds, in one place. First the blocks, then the plain items in the order
 * they are registered in ({@link AshfallBlocks}, {@link AshfallItems}), the Oil Regolith, and after them
 * whatever else is registered under {@code ashfall:}, by id. The dimension markers ({@link AshfallDimensionMarkers}) stay out.
 */
public final class AshfallTabs {

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB,
            AshfallCore.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> Ashfall = TABS.register("ashfall", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.ashfall"))
            .icon(() -> new ItemStack(AshfallBlocks.EUV_LIGHT_SOURCE.get()))
            .displayItems((parameters, output) -> contents().forEach(output::accept))
            .build());

    private AshfallTabs() {}

    /** What the tab shows, every item once. */
    public static List<ItemStack> contents() {
        Set<Item> items = new LinkedHashSet<>();
        for (DeferredRegister<Item> register : List.<DeferredRegister<Item>>of(AshfallBlocks.ITEMS, AshfallItems.ITEMS,
                AshfallSpace.ITEMS)) {
            for (DeferredHolder<Item, ? extends Item> entry : register.getEntries()) items.add(entry.get());
        }
        // anything registered somewhere else: sorted, so the tab does not depend on a world's registry order
        List<Identifier> ids = new ArrayList<>(BuiltInRegistries.ITEM.keySet());
        ids.removeIf(id -> !id.getNamespace().equals(AshfallCore.MOD_ID));
        ids.sort(null);
        for (Identifier id : ids) items.add(BuiltInRegistries.ITEM.getValue(id));
        items.remove(Items.AIR);
        // the dimension markers are icons of GregTech's recipe pages, not things to hold
        items.removeIf(AshfallDimensionMarkers::isMarker);
        List<ItemStack> stacks = new ArrayList<>(items.size());
        for (Item item : items) stacks.add(new ItemStack(item));
        return stacks;
    }

    public static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
