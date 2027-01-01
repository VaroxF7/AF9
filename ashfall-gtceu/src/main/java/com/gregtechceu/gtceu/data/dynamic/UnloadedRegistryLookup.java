package com.gregtechceu.gtceu.data.dynamic;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import com.mojang.serialization.Lifecycle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Stands in for a registry whose data files are still to be read. References to its entries can be written to JSON,
 * but their values are not known yet.
 */
record UnloadedRegistryLookup<T>(ResourceKey<? extends Registry<? extends T>> key,
                                 Map<ResourceKey<T>, Holder.Reference<T>> references)
        implements HolderLookup.RegistryLookup<T> {

    private static final List<ResourceKey<? extends Registry<?>>> USED_BY_LOOT = List.of(Registries.PREDICATE,
            Registries.ITEM_MODIFIER, Registries.LOOT_TABLE);

    private UnloadedRegistryLookup(ResourceKey<? extends Registry<? extends T>> key) {
        this(key, new HashMap<>());
    }

    /** The given registries, plus stand-ins for those that loot tables refer to and that load after them. */
    static HolderLookup.Provider complete(HolderLookup.Provider registries) {
        return HolderLookup.Provider.create(Stream.concat(registries.listRegistries(), USED_BY_LOOT.stream()
                .filter(key -> registries.lookup(key).isEmpty())
                .map(UnloadedRegistryLookup::create)));
    }

    static <T> HolderLookup.RegistryLookup<T> of(ResourceKey<? extends Registry<T>> key) {
        return new UnloadedRegistryLookup<>(key);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static HolderLookup.RegistryLookup<?> create(ResourceKey<? extends Registry<?>> key) {
        return new UnloadedRegistryLookup(key);
    }

    @Override
    public Lifecycle registryLifecycle() {
        return Lifecycle.stable();
    }

    @Override
    public Optional<Holder.Reference<T>> get(ResourceKey<T> id) {
        return Optional.of(references.computeIfAbsent(id, key -> Holder.Reference.createStandAlone(this, key)));
    }

    @Override
    public Optional<HolderSet.Named<T>> get(TagKey<T> id) {
        return Optional.empty();
    }

    @Override
    public Stream<Holder.Reference<T>> listElements() {
        return Stream.empty();
    }

    @Override
    public Stream<HolderSet.Named<T>> listTags() {
        return Stream.empty();
    }
}
