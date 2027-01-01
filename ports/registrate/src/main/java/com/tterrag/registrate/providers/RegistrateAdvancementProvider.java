package com.tterrag.registrate.providers;

import com.tterrag.registrate.AbstractRegistrate;
import lombok.Getter;
import lombok.extern.log4j.Log4j2;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;

import org.jspecify.annotations.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

@Log4j2
public class RegistrateAdvancementProvider implements RegistrateProvider, Consumer<AdvancementHolder>, BootstrapContext<Advancement> {

    private final AbstractRegistrate<?> owner;
    private final CompletableFuture<HolderLookup.Provider> registriesLookup;
    private final DatapackBuiltinEntriesProvider delegate;
    @Getter
    private HolderLookup.@Nullable Provider provider;
    private @Nullable BootstrapContext<Advancement> bootstrapContext;
    private final Set<Identifier> seenAdvancements = new HashSet<>();

    public RegistrateAdvancementProvider(AbstractRegistrate<?> owner, PackOutput packOutputIn, CompletableFuture<HolderLookup.Provider> registriesLookupIn) {
        this.owner = owner;
        this.registriesLookup = registriesLookupIn;
        RegistrySetBuilder builder = new RegistrySetBuilder();
        builder.add(Registries.ADVANCEMENT, context -> {
            this.provider = this.registriesLookup.join();
            this.bootstrapContext = context;
            this.seenAdvancements.clear();
            try {
                owner.genData(ProviderType.ADVANCEMENT, this);
            } finally {
                this.bootstrapContext = null;
            }
        });
        this.delegate = DatapackBuiltinEntriesProvider.forReloadableLayer(
                packOutputIn, "Advancements", RegistrateDatapackProvider.withoutReloadable(registriesLookupIn), registriesLookupIn, builder, Set.of(owner.getModid()));
    }

    public <T> Holder<T> resolve(ResourceKey<T> key) {
        if (provider == null) throw new IllegalStateException("Cannot resolve holder before provider is initialized");
        return provider.lookupOrThrow(key.registryKey()).getOrThrow(key);
    }

    public MutableComponent title(String category, String name, String title) {
        return owner.addLang("advancements", Identifier.fromNamespaceAndPath(category, name), "title", title);
    }

    public MutableComponent desc(String category, String name, String desc) {
        return owner.addLang("advancements", Identifier.fromNamespaceAndPath(category, name), "description", desc);
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        return delegate.run(cache);
    }

    private BootstrapContext<Advancement> activeContext() {
        BootstrapContext<Advancement> ctx = this.bootstrapContext;
        if (ctx == null) {
            throw new IllegalStateException("Cannot accept advancements outside of datagen run");
        }
        return ctx;
    }

    @Override
    public Holder.Reference<Advancement> register(ResourceKey<Advancement> key, Advancement value) {
        if (!seenAdvancements.add(key.identifier())) {
            throw new IllegalStateException("Duplicate advancement " + key.identifier());
        }
        return activeContext().register(key, value);
    }

    @Override
    public Holder.Reference<Advancement> register(ResourceKey<Advancement> key, Advancement value, ICondition... conditions) {
        if (!seenAdvancements.add(key.identifier())) {
            throw new IllegalStateException("Duplicate advancement " + key.identifier());
        }
        return activeContext().register(key, value, conditions);
    }

    @Override
    public <S> HolderGetter<S> lookup(ResourceKey<? extends Registry<? extends S>> key) {
        return activeContext().lookup(key);
    }

    @Deprecated
    @Override
    public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
        return activeContext().listContextElements(key);
    }

    @Override
    public <S> Optional<HolderLookup<S>> holderLookup(ResourceKey<? extends Registry<? extends S>> registry) {
        return activeContext().holderLookup(registry);
    }

    @Override
    public void accept(@Nullable AdvancementHolder holder) {
        withConditions(holder, List.of());
    }

    public void withConditions(@Nullable AdvancementHolder holder, List<ICondition> conditions) {
        Objects.requireNonNull(holder, "Cannot accept a null advancement");
        BootstrapContext<Advancement> ctx = activeContext();
        if (!seenAdvancements.add(holder.id())) {
            throw new IllegalStateException("Duplicate advancement " + holder.id());
        }
        if (conditions.isEmpty()) {
            holder.register(ctx);
        } else {
            holder.register(ctx, conditions.toArray(ICondition[]::new));
        }
    }

    @Override
    public String getName() {
        return "Advancements";
    }
}
