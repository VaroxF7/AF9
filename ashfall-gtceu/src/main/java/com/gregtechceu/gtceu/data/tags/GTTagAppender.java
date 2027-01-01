package com.gregtechceu.gtceu.data.tags;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagBuilder;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagKey;

import com.tterrag.registrate.providers.RegistrateTagsProvider;

import java.util.Objects;

/** Fills a tag with things that are registered already, or with ids of things from mods that may be missing. */
public final class GTTagAppender<T> {

    private final TagBuilder builder;
    private final Registry<T> registry;

    private GTTagAppender(TagBuilder builder, Registry<T> registry) {
        this.builder = builder;
        this.registry = registry;
    }

    @SuppressWarnings("unchecked")
    public static <T> GTTagAppender<T> tag(RegistrateTagsProvider<T> provider, TagKey<T> tag) {
        Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValue(provider.registry().identifier());
        return new GTTagAppender<>(provider.rawBuilder(tag), Objects.requireNonNull(registry));
    }

    private Identifier id(T value) {
        return registry.getResourceKey(value).orElseThrow().identifier();
    }

    @SafeVarargs
    public final GTTagAppender<T> add(T... values) {
        for (T value : values) builder.addElement(id(value));
        return this;
    }

    public GTTagAppender<T> addOptional(Identifier id) {
        builder.addOptionalElement(id);
        return this;
    }

    public GTTagAppender<T> addTag(TagKey<T> tag) {
        builder.addTag(tag.location());
        return this;
    }

    @SafeVarargs
    public final GTTagAppender<T> addTags(TagKey<T>... tags) {
        for (TagKey<T> tag : tags) addTag(tag);
        return this;
    }

    public GTTagAppender<T> addOptionalTag(Identifier tag) {
        builder.addOptionalTag(tag);
        return this;
    }

    @SafeVarargs
    public final GTTagAppender<T> remove(T... values) {
        for (T value : values) builder.remove(TagEntry.element(id(value)));
        return this;
    }
}
