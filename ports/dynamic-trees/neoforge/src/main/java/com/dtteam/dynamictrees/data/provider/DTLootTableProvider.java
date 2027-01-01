package com.dtteam.dynamictrees.data.provider;

import com.dtteam.dynamictrees.loot.DTLootParameterSets;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * @author Harley O'Connor
 */
public class DTLootTableProvider extends LootTableProvider {

    public DTLootTableProvider(String modId, CompletableFuture<HolderLookup.Provider> registries) {
        super(Set.of(),
                Stream.concat(Stream.of(LootContextParamSets.BLOCK), DTLootParameterSets.getRegisteredSets().values().stream())
                        .map(set -> new SubProviderEntry(ctx -> new DTBlockLootSubProvider(ctx, registries.join(), modId, set), set))
                        .toList());
    }

}
