package com.gregtechceu.gtceu.common.data.loot;

import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.core.registries.Registries;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class GTLootContextParamSets {

    private static final DeferredRegister<ContextKeySet> CONTEXT_KEY_SETS = DeferredRegister
            .create(Registries.CONTEXT_KEY_SET, GTCEu.MOD_ID);

    public static final DeferredHolder<ContextKeySet, ContextKeySet> SPOILAGE = CONTEXT_KEY_SETS
            .register("spoilage", () -> new ContextKeySet.Builder()
                    .required(LootContextParams.ORIGIN)
                    .optional(LootContextParams.THIS_ENTITY)
                    .optional(LootContextParams.BLOCK_ENTITY)
                    .optional(LootContextParams.BLOCK_STATE)
                    .build());

    public static void init(IEventBus modBus) {
        CONTEXT_KEY_SETS.register(modBus);
    }
}
