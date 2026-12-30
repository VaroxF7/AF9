package com.tterrag.registrate.providers.loot;

import com.google.common.collect.BiMap;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Multimap;
import com.tterrag.registrate.AbstractRegistrate;
import com.tterrag.registrate.providers.ProviderType;
import com.tterrag.registrate.providers.RegistrateProvider;
import com.tterrag.registrate.util.nullness.NonNullConsumer;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class RegistrateLootTableProvider implements RegistrateProvider {

    @FunctionalInterface
    public interface LootCreatorFactory<T extends RegistrateLootTables> {
        T create(LootTableSubProvider.Context output, HolderLookup.Provider provider, AbstractRegistrate<?> parent, Consumer<T> callback);
    }

    public interface LootType<T extends RegistrateLootTables> {

        LootType<RegistrateBlockLootTables> BLOCK = register("block", LootContextParamSets.BLOCK, RegistrateBlockLootTables::new);
        LootType<RegistrateEntityLootTables> ENTITY = register("entity", LootContextParamSets.ENTITY, RegistrateEntityLootTables::new);

        T getLootCreator(LootTableSubProvider.Context output, HolderLookup.Provider provider, AbstractRegistrate<?> parent, Consumer<T> callback);

        ContextKeySet getLootSet();

        static <T extends RegistrateLootTables> LootType<T> register(String name, ContextKeySet set, LootCreatorFactory<T> factory) {
            LootType<T> type = new LootType<>() {
                @Override
                public T getLootCreator(LootTableSubProvider.Context output, HolderLookup.Provider provider, AbstractRegistrate<?> parent, Consumer<T> callback) {
                    return factory.create(output, provider, parent, callback);
                }

                @Override
                public ContextKeySet getLootSet() {
                    return set;
                }
            };
            LOOT_TYPES.put(name, type);
            return type;
        }
    }

    private static final Map<String, LootType<?>> LOOT_TYPES = new HashMap<>();

    private final AbstractRegistrate<?> parent;

    private final Multimap<LootType<?>, Consumer<? super RegistrateLootTables>> specialLootActions = HashMultimap.create();
    private final Multimap<ContextKeySet, Consumer<BiConsumer<ResourceKey<LootTable>, LootTable.Builder>>> lootActions = HashMultimap.create();
    private final Set<RegistrateLootTables> currentLootCreators = new HashSet<>();

    private final CompletableFuture<HolderLookup.Provider> provider;
    private final DatapackBuiltinEntriesProvider delegate;

    public RegistrateLootTableProvider(AbstractRegistrate<?> parent, PackOutput packOutput, CompletableFuture<HolderLookup.Provider> provider) {
        this.parent = parent;
        this.provider = provider;
        RegistrySetBuilder builder = new RegistrySetBuilder();
        builder.add(Registries.LOOT_TABLE, context -> new LootTableProvider(Set.of(), getTables()).run(context));
        this.delegate = DatapackBuiltinEntriesProvider.forReloadableLayer(
                packOutput, "Loot Tables", provider, provider, builder, Set.of(parent.getModid()));
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        return delegate.run(cache);
    }

    @Override
    public String getName() {
        return "Loot Tables";
    }

    public HolderLookup.Provider getProvider() {
        return provider.getNow(null);
    }

    public <T> Holder<T> resolve(ResourceKey<T> key) {
        return getProvider().lookupOrThrow(key.registryKey()).getOrThrow(key);
    }

    @SuppressWarnings("unchecked")
    public <T extends RegistrateLootTables> void addLootAction(LootType<T> type, NonNullConsumer<T> action) {
        this.specialLootActions.put(type, (Consumer<RegistrateLootTables>) action);
    }

    public void addLootAction(ContextKeySet set, Consumer<BiConsumer<ResourceKey<LootTable>, LootTable.Builder>> action) {
        this.lootActions.put(set, action);
    }

    private LootTableSubProvider getLootCreator(LootTableSubProvider.Context output, AbstractRegistrate<?> parent, LootType<?> type) {
        RegistrateLootTables creator = type.getLootCreator(output, provider.join(), parent, cons -> specialLootActions.get(type).forEach(c -> c.accept(cons)));
        currentLootCreators.add(creator);
        return creator;
    }

    private static final BiMap<Identifier, ContextKeySet> SET_REGISTRY = Objects.requireNonNull(ObfuscationReflectionHelper.getPrivateValue(LootContextParamSets.class, null, "REGISTRY"));

    public List<LootTableProvider.SubProviderEntry> getTables() {
        parent.genData(ProviderType.LOOT, this);
        currentLootCreators.clear();
        ImmutableList.Builder<LootTableProvider.SubProviderEntry> builder = ImmutableList.builder();
        for (LootType<?> type : LOOT_TYPES.values()) {
            builder.add(new LootTableProvider.SubProviderEntry(output -> getLootCreator(output, parent, type), type.getLootSet()));
        }
        for (ContextKeySet set : SET_REGISTRY.values()) {
            builder.add(new LootTableProvider.SubProviderEntry(output -> () -> lootActions.get(set).forEach(a -> a.accept(output::accept)), set));
        }
        return builder.build();
    }
}
