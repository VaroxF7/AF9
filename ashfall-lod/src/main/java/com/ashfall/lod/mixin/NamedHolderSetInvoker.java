package com.ashfall.lod.mixin;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Fills tags that belong to SeedGen's own registries only. */
@Mixin(HolderSet.Named.class)
public interface NamedHolderSetInvoker<T> {

    @Invoker("bind")
    void ashfall_lod$bind(List<Holder<T>> contents);
}
