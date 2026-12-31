package com.ashfall.terrain.registry;

import java.util.function.Supplier;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * NeoForge's {@link DeferredRegister} that hands out {@link RegistryObject}s and tells {@link Props} the id of the thing being made: since 1.21.2 the
 * properties of a block or item have to know its id before the block or item is constructed.
 */
public final class Register<R> {

    private final DeferredRegister<R> register;

    private Register(DeferredRegister<R> register) {
        this.register = register;
    }

    public static <R> Register<R> create(ResourceKey<? extends Registry<R>> registry, String namespace) {
        return new Register<>(DeferredRegister.create(registry, namespace));
    }

    public <T extends R> RegistryObject<T> register(String name, Supplier<? extends T> make) {
        return new RegistryObject<>(register.<T>register(name, id -> Props.making(id, make)));
    }

    /** Worlds and data packs that name {@code from} get {@code to}. */
    public void addAlias(Identifier from, Identifier to) {
        register.addAlias(from, to);
    }

    public void register(IEventBus modBus) {
        register.register(modBus);
    }
}
