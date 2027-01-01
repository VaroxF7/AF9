package com.ashfall.terrain.registry;

import java.util.function.Supplier;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * A thing of Terra's in a registry: {@link #get()} once it is registered, {@link #isPresent()} to ask whether it is (it is not in unit tests, and the
 * generator then uses blocks of the game). One type parameter instead of the two of a {@link DeferredHolder}, so the lists of blocks stay readable.
 */
public final class RegistryObject<T> implements Supplier<T> {

    private final DeferredHolder<? super T, ? extends T> holder;

    RegistryObject(DeferredHolder<? super T, ? extends T> holder) {
        this.holder = holder;
    }

    @Override
    public T get() {
        return holder.get();
    }

    public boolean isPresent() {
        return holder.isBound();
    }

    public Identifier getId() {
        return holder.getId();
    }

    /** The holder in the registry {@code R} the thing was registered in. */
    @SuppressWarnings("unchecked")
    public <R> Holder<R> holder() {
        return (Holder<R>) holder;
    }
}
