package com.ashfall.core.registry;

import com.ashfall.core.AshfallCore;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.List;

/**
 * The mod's ids from Minecraft 1.20.1, where it was {@code af9}: every {@code ashfall:} entry also answers to its old name, so
 * stacks, blocks and filters saved under it keep their item.
 */
public final class OldIds {

    private static final String OLD = "af9";

    private OldIds() {}

    public static void register(IEventBus modBus) {
        // last: after every DeferredRegister has put its entries in
        modBus.addListener(EventPriority.LOWEST, (RegisterEvent event) -> alias(event.getRegistry()));
    }

    private static void alias(Registry<?> registry) {
        for (Identifier id : List.copyOf(registry.keySet())) {
            if (!id.getNamespace().equals(AshfallCore.MOD_ID)) continue;
            Identifier old = Identifier.fromNamespaceAndPath(OLD, id.getPath());
            if (!registry.containsKey(old)) registry.addAlias(old, id);
        }
    }
}
