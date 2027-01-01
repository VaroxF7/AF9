package com.ashfall.quests.neoforge;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.engine.QuestProgressEngine.InventoryItemView;
import com.ashfall.quests.model.ItemMatcher;
import com.ashfall.quests.model.SnbtCodec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JavaOps;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Translates between items of the game and the ids and data that quest files use for them, including the NBT that
 * files from Minecraft 1.20 and older carry.
 */
public final class GameItems {

    /** Data version of Minecraft 1.20.1, the last version whose quest files store items as NBT. */
    private static final int LEGACY_DATA_VERSION = 3465;
    private static final int MAX_EXAMPLES = 128;

    private static final Map<Map.Entry<String, Map<String, Object>>, Map<String, Object>> NORMALIZED = new ConcurrentHashMap<>();
    private static volatile HolderLookup.@Nullable Provider registries;

    private GameItems() {
    }

    /** Lets item matchers and the quest reader use the running game. */
    public static void init() {
        ItemMatcher.DataNormalizers.use(new ItemMatcher.DataNormalizer() {
            @Override
            public Map<String, Object> normalize(String itemId, Map<String, Object> data) {
                HolderLookup.Provider access = registries;
                return access == null ? data
                        : NORMALIZED.computeIfAbsent(Map.entry(itemId, data),
                                key -> describe(patchOf(itemId, data, access), access));
            }

            @Override
            public String currentId(String itemId) {
                return GameItems.currentId(itemId);
            }
        });
    }

    /** Sets the registries that item data refers to, for example enchantments. They change with every world. */
    public static void useRegistries(HolderLookup.Provider access) {
        registries = access;
        NORMALIZED.clear();
    }

    /** Vanilla items are renamed now and then; an old name still finds its item. */
    private static String currentId(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        if (id == null || !id.getNamespace().equals("minecraft") || BuiltInRegistries.ITEM.containsKey(id)) {
            return itemId;
        }
        String fixed = DataFixers.getDataFixer().update(References.ITEM_NAME,
                new Dynamic<>(NbtOps.INSTANCE, StringTag.valueOf(id.toString())),
                LEGACY_DATA_VERSION, currentDataVersion()).asString(itemId);
        Identifier fixedId = Identifier.tryParse(fixed);
        return fixedId != null && BuiltInRegistries.ITEM.containsKey(fixedId) ? fixed : itemId;
    }

    private static int currentDataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    // ------------------------------------------------------- from the quest file

    public static boolean exists(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        return id != null && BuiltInRegistries.ITEM.containsKey(id);
    }

    /** The item of a quest file, or an empty stack if the game has no such item. */
    public static ItemStack stack(String itemId, Map<String, Object> data, int count, HolderLookup.Provider access) {
        if (!exists(itemId)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(itemId)), count);
        if (!data.isEmpty()) {
            stack.applyComponents(patchOf(itemId, data, access));
        }
        return stack;
    }

    /** What stands in for an item that the game does not have, for display only. */
    public static ItemStack missing(String itemId) {
        ItemStack stack = new ItemStack(Items.BARRIER);
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("gui.ashfall_quests.missing_item", itemId)
                .withStyle(style -> style.withItalic(false).withColor(ChatFormatting.RED)));
        return stack;
    }

    public static boolean isMissing(ItemStack stack) {
        return stack.is(Items.BARRIER) && stack.get(DataComponents.CUSTOM_NAME) instanceof Component name
                && name.getContents() instanceof TranslatableContents text
                && text.getKey().equals("gui.ashfall_quests.missing_item");
    }

    private static DataComponentPatch patchOf(String itemId, Map<String, Object> data, HolderLookup.Provider access) {
        CompoundTag components = (CompoundTag) toTag(data);
        // Names of components always have a namespace, the top level names of old NBT practically never do.
        if (!data.isEmpty() && !data.keySet().stream().allMatch(key -> key.contains(":"))) {
            CompoundTag old = new CompoundTag();
            old.putString("id", itemId);
            old.putByte("Count", (byte) 1);
            old.put("tag", components);
            Tag fixed = DataFixers.getDataFixer().update(References.ITEM_STACK,
                    new Dynamic<>(NbtOps.INSTANCE, old), LEGACY_DATA_VERSION, currentDataVersion()).getValue();
            components = ((CompoundTag) fixed).getCompoundOrEmpty("components");
        }
        var ops = access.createSerializationContext(NbtOps.INSTANCE);
        CompoundTag valid = new CompoundTag();
        // One by one, so that a component of a missing mod does not take the others with it.
        for (String key : components.keySet()) {
            CompoundTag single = new CompoundTag();
            single.put(key, components.get(key));
            DataComponentPatch.CODEC.parse(ops, single)
                    .resultOrPartial(error -> AshfallQuests.LOGGER.debug("Item data of {}: {}", itemId, error))
                    .ifPresent(patch -> valid.put(key, single.get(key)));
        }
        return DataComponentPatch.CODEC.parse(ops, valid).result().orElse(DataComponentPatch.EMPTY);
    }

    private static Tag toTag(@Nullable Object value) {
        return switch (value) {
            case null -> new CompoundTag();
            case Map<?, ?> map -> {
                CompoundTag out = new CompoundTag();
                map.forEach((k, v) -> out.put(String.valueOf(k), toTag(v)));
                yield out;
            }
            case SnbtCodec.TypedList numbers -> {
                long[] values = numbers.stream().mapToLong(n -> ((Number) n).longValue()).toArray();
                yield switch (numbers.type()) {
                    case 'B' -> {
                        byte[] bytes = new byte[values.length];
                        for (int i = 0; i < bytes.length; i++) {
                            bytes[i] = (byte) values[i];
                        }
                        yield new ByteArrayTag(bytes);
                    }
                    case 'I' -> new IntArrayTag(java.util.Arrays.stream(values).mapToInt(v -> (int) v).toArray());
                    default -> new LongArrayTag(values);
                };
            }
            case List<?> list -> {
                ListTag out = new ListTag();
                list.forEach(element -> out.add(toTag(element)));
                yield out;
            }
            case Boolean b -> ByteTag.valueOf(b);
            case Byte n -> ByteTag.valueOf(n);
            case Short n -> ShortTag.valueOf(n);
            case Integer n -> IntTag.valueOf(n);
            case Long n -> LongTag.valueOf(n);
            case Float n -> FloatTag.valueOf(n);
            case Number n -> DoubleTag.valueOf(n.doubleValue());
            default -> StringTag.valueOf(String.valueOf(value));
        };
    }

    // ---------------------------------------------------------- from the game

    /** Describes an item the way item matchers see it. */
    public static InventoryItemView view(int slot, ItemStack stack, HolderLookup.Provider access) {
        return new InventoryItemView(slot, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(),
                tagsOf(stack), stack.isComponentsPatchEmpty() ? Map.of() : describe(stack.getComponentsPatch(), access));
    }

    private static Set<String> tagsOf(ItemStack stack) {
        Set<String> tags = new LinkedHashSet<>();
        stack.typeHolder().tags().forEach(tag -> tags.add(tag.location().toString()));
        if (stack.getItem() instanceof BlockItem) {
            tags.add(ItemMatcher.BLOCK_MARKER);
        }
        return tags;
    }

    private static Map<String, Object> describe(DataComponentPatch patch, HolderLookup.Provider access) {
        Map<String, Object> out = new LinkedHashMap<>();
        Object encoded = DataComponentPatch.CODEC.encodeStart(access.createSerializationContext(JavaOps.INSTANCE), patch)
                .resultOrPartial(error -> AshfallQuests.LOGGER.debug("Item data cannot be compared: {}", error))
                .orElse(Map.of());
        if (encoded instanceof Map<?, ?> map) {
            map.forEach((k, v) -> out.put(String.valueOf(k), v));
        }
        return out;
    }

    /** Items that a matcher accepts, to be shown in the quest book. Empty if the game has none. */
    public static List<ItemStack> examples(ItemMatcher matcher, HolderLookup.Provider access) {
        List<ItemStack> out = new ArrayList<>();
        switch (matcher) {
            case ItemMatcher.ExactItem item -> {
                ItemStack stack = stack(item.itemId(), item.components(), 1, access);
                if (!stack.isEmpty()) {
                    out.add(stack);
                }
            }
            case ItemMatcher.OrMatcher or -> or.matchers().forEach(part -> out.addAll(examples(part, access)));
            case ItemMatcher.TagMatcher tag -> {
                Registry<Item> items = BuiltInRegistries.ITEM;
                for (String name : tag.names()) {
                    Identifier id = Identifier.tryParse(name);
                    if (id != null && out.isEmpty()) {
                        items.getTagOrEmpty(TagKey.create(Registries.ITEM, id))
                                .forEach(holder -> out.add(new ItemStack(holder)));
                    }
                }
            }
            case ItemMatcher.UnknownMatcher ignored -> {
            }
            default -> {
                for (Item item : BuiltInRegistries.ITEM) {
                    ItemStack stack = new ItemStack(item);
                    if (!stack.isEmpty() && matcher.matches(BuiltInRegistries.ITEM.getKey(item).toString(),
                            tagsOf(stack), Map.of())) {
                        out.add(stack);
                        if (out.size() >= MAX_EXAMPLES) {
                            break;
                        }
                    }
                }
            }
        }
        return out.size() > MAX_EXAMPLES ? List.copyOf(out.subList(0, MAX_EXAMPLES)) : out;
    }
}
