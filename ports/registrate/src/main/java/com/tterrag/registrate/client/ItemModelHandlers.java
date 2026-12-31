package com.tterrag.registrate.client;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import com.tterrag.registrate.providers.json.ItemDefinitions;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.function.Function;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lets items compute tints and model properties in code. Item definitions refer to them by the types in
 * {@link ItemDefinitions}.
 */
public final class ItemModelHandlers {

    /** Returns the value which an item definition compares to its thresholds. */
    @FunctionalInterface
    public interface PropertyFunction {

        float get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed);
    }

    private static final Map<Item, ItemColor> COLORS = new ConcurrentHashMap<>();
    private static final Table<Item, Identifier, PropertyFunction> PROPERTIES = HashBasedTable.create();
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private static final List<Function<Item, @Nullable Identifier>> MODEL_TYPES = new CopyOnWriteArrayList<>();

    private ItemModelHandlers() {}

    /**
     * Lets items use another item model type than {@code minecraft:model} in their generated definitions. The type has
     * to read the same fields. The function returns null for items that it does not care about.
     */
    public static void registerModelTypes(Function<Item, @Nullable Identifier> types) {
        MODEL_TYPES.add(types);
    }

    /** The item model type that definitions of the item should use. */
    public static Identifier getModelType(Item item) {
        for (Function<Item, @Nullable Identifier> types : MODEL_TYPES) {
            Identifier type = types.apply(item);
            if (type != null) return type;
        }
        return ItemDefinitions.MODEL;
    }

    /** Registers the tint source and property types on the given mod bus, once per game. */
    public static void registerTypes(IEventBus bus) {
        if (!REGISTERED.compareAndSet(false, true)) return;
        bus.addListener(RegisterEvent.class, e -> {
            e.register(ClientRegistries.ITEM_TINT_SOURCE_TYPE, ItemDefinitions.COLOR, () -> Tint.MAP_CODEC);
            e.register(ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, ItemDefinitions.PROPERTY, () -> Property.MAP_CODEC);
        });
    }

    public static void registerColor(Item item, ItemColor color) {
        COLORS.put(item, color);
    }

    public static boolean hasColor(Item item) {
        return COLORS.containsKey(item);
    }

    public static void registerProperty(Item item, Identifier key, PropertyFunction function) {
        synchronized (PROPERTIES) {
            PROPERTIES.put(item, key, function);
        }
    }

    public record Tint(int layer) implements ItemTintSource {

        public static final MapCodec<Tint> MAP_CODEC = Codec.INT.fieldOf("layer").xmap(Tint::new, Tint::layer);

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            ItemColor color = COLORS.get(stack.getItem());
            return color == null ? -1 : ARGB.opaque(color.getColor(stack, layer));
        }

        @Override
        public MapCodec<Tint> type() {
            return MAP_CODEC;
        }
    }

    public record Property(Identifier key) implements RangeSelectItemModelProperty {

        public static final MapCodec<Property> MAP_CODEC = RecordCodecBuilder.mapCodec(
                i -> i.group(Identifier.CODEC.fieldOf("key").forGetter(Property::key)).apply(i, Property::new));

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            PropertyFunction function = PROPERTIES.get(stack.getItem(), key);
            return function == null ? 0 : function.get(stack, level, owner == null ? null : owner.asLivingEntity(), seed);
        }

        @Override
        public MapCodec<Property> type() {
            return MAP_CODEC;
        }
    }
}
