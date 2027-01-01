package com.dtteam.dynamictrees.data;

import com.dtteam.dynamictrees.api.registry.Registry;
import com.dtteam.dynamictrees.data.provider.*;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * @author Harley O'Connor
 */
public final class GatherDataHelper {
    private static final Map<String, Generator<DTDataProvider.Language, String>> extraLangGenerators = new HashMap<>();
    private static final Map<String, BiGenerator<BlockModelGenerators, ItemModelGenerators, String>> extraModelGenerators = new HashMap<>();

    public static void gatherClientData(final String modId, final GatherDataEvent.Client event, Generator<DTDataProvider.Language, String> generator, Registry<?>... registries) {
        addLangGenerator(modId, generator);
        gatherClientData(modId, event, registries);
    }
    public static void gatherClientData(final String modId, final GatherDataEvent.Client event, Registry<?>... registries) {
        gatherLangData(modId, event, registries);
        gatherSpriteAndModelData(modId, event, registries);
        gatherTagData(modId, event);
        gatherLootData(modId, event);
    }

    public static void gatherServerData(final String modId, final GatherDataEvent.Server event, Registry<?>... registries) {

    }

    public static void gatherTagData(final String modId, final GatherDataEvent.Client event) {
        CompletableFuture<HolderLookup.Provider> lookupProvider = event.registries();
        event.addProvider(output -> new DTBlockTagsProvider(output, lookupProvider, modId));
        event.addProvider(output -> new DTItemTagsProvider(output, lookupProvider, modId));
    }

    public static void gatherSpriteAndModelData(final String modId, final GatherDataEvent.Client event, Registry<?>... registries) {
        CompletableFuture<HolderLookup.Provider> lookupProvider = event.registries();
        event.addProvider(output -> new DTSpriteSourceProvider(output, lookupProvider, modId, registries));
        event.addProvider(output -> new DTModelProvider(output, modId, Arrays.asList(registries)));
    }

    public static void gatherLootData(final String modId, final GatherDataEvent.Client event) {
        CompletableFuture<HolderLookup.Provider> lookupProvider = event.registries();
        var lootProvider = new DTLootTableProvider(modId, lookupProvider);
        var builder = new RegistrySetBuilder().add(Registries.LOOT_TABLE, lootProvider::run);
        // the event hands out the world registries and the reloadable ones (loot tables) in one lookup; the first
        // argument has to be without the latter, or every one of them would be there twice
        CompletableFuture<HolderLookup.Provider> worldLookup = lookupProvider.thenApply(all -> HolderLookup.Provider.create(
                all.listRegistries().filter(registry -> RegistryDataLoader.RELOADABLE_REGISTRIES.stream()
                        .noneMatch(data -> data.key().equals(registry.key())))));
        event.addProvider(output -> DatapackBuiltinEntriesProvider.forReloadableLayer(
                output, modId + " DT Loot Tables", worldLookup, lookupProvider, builder, Set.of(modId)));
    }

    public static void gatherLangData(final String modId, final GatherDataEvent.Client event, Registry<?>... registries){
        event.addProvider(output -> new DTLangProvider(output, modId, Arrays.asList(registries)));
    }

    public static void addLangGenerator(String modId, Generator<DTDataProvider.Language, String> generator) {
        GatherDataHelper.extraLangGenerators.put(modId,generator);
    }

    public static Generator<DTDataProvider.Language, String> getExtraLangGenerator(String modId) {
        return extraLangGenerators.get(modId);
    }

    public static void addModelGenerator(String modId, BiGenerator<BlockModelGenerators, ItemModelGenerators, String> generator) {
        GatherDataHelper.extraModelGenerators.put(modId,generator);
    }

    public static BiGenerator<BlockModelGenerators, ItemModelGenerators, String> getExtraModelGenerator(String modId) {
        return extraModelGenerators.get(modId);
    }
}
