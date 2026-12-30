package com.ashfall.terrain.config;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Strongly-typed metadata descriptor for a single Novigen configuration option.
 * Used by both the standalone config screen and embeddable Noviux settings pages.
 */
public final class SettingEntry<T> {

    public enum ValueType {
        BOOLEAN,
        FLOAT,
        INTEGER
    }

    private final String key;
    private final String name;
    private final String comment;
    private final AshfallCategory category;
    private final ValueType valueType;
    private final T defaultValue;
    private final double minValue;
    private final double maxValue;
    private final boolean requiresRestart;
    private final Supplier<T> getter;
    private final Consumer<T> setter;

    public SettingEntry(
            String key,
            String name,
            String comment,
            AshfallCategory category,
            ValueType valueType,
            T defaultValue,
            double minValue,
            double maxValue,
            boolean requiresRestart,
            Supplier<T> getter,
            Consumer<T> setter) {
        this.key = key;
        this.name = name;
        this.comment = comment;
        this.category = category;
        this.valueType = valueType;
        this.defaultValue = defaultValue;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.requiresRestart = requiresRestart;
        this.getter = getter;
        this.setter = setter;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public String getComment() {
        return comment;
    }

    public AshfallCategory getCategory() {
        return category;
    }

    public ValueType getValueType() {
        return valueType;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public double getMinValue() {
        return minValue;
    }

    public double getMaxValue() {
        return maxValue;
    }

    public boolean isRequiresRestart() {
        return requiresRestart;
    }

    public T get() {
        return getter.get();
    }

    public void set(T value) {
        setter.accept(value);
    }

    public void resetToDefault() {
        setter.accept(defaultValue);
    }

    public boolean isDefault() {
        T current = get();
        if (current instanceof Float f && defaultValue instanceof Float d) {
            return Math.abs(f - d) < 1e-5f;
        }
        return defaultValue.equals(current);
    }
}
