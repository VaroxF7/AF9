package com.gregtechceu.gtceu.data.model.state;

import net.minecraft.world.level.block.state.properties.Property;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Picks a {@link Variant} by the values of one or two block state properties. */
public final class PropertyDispatch {

    private final List<Property<?>> properties;
    /** Variant key as in the blockstate file, such as {@code facing=north}, to variant. */
    private final Map<String, Variant> variants = new LinkedHashMap<>();

    private PropertyDispatch(List<Property<?>> properties) {
        this.properties = properties;
    }

    public static <T extends Comparable<T>> PropertyDispatch of(Property<T> property, Function<T, Variant> variant) {
        PropertyDispatch dispatch = new PropertyDispatch(List.of(property));
        for (T value : property.getPossibleValues()) {
            dispatch.variants.put(key(property, value), variant.apply(value));
        }
        return dispatch;
    }

    public static <A extends Comparable<A>, B extends Comparable<B>> PropertyDispatch of(Property<A> first,
                                                                                         Property<B> second,
                                                                                         BiFunction<A, B, Variant> variant) {
        PropertyDispatch dispatch = new PropertyDispatch(List.of(first, second));
        for (A a : first.getPossibleValues()) {
            for (B b : second.getPossibleValues()) {
                dispatch.variants.put(key(first, a) + "," + key(second, b), variant.apply(a, b));
            }
        }
        return dispatch;
    }

    private static <T extends Comparable<T>> String key(Property<T> property, T value) {
        return property.getName() + "=" + property.getName(value);
    }

    public List<Property<?>> getProperties() {
        return properties;
    }

    public Map<String, Variant> getVariants() {
        return variants;
    }
}
