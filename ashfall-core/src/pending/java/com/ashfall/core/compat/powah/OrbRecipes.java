package com.ashfall.core.compat.powah;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.Item;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * Counted ingredients for Powah's Energizing Orb. Powah's orb takes one item per slot and one ingredient per item; a
 * recipe of this pack may say {@code {"item": "gtceu:steel_rod", "count": 4}} and the orb then wants four of them in a
 * slot (up to a stack). All of it is plain logic on stacks and ingredients: the mixins in {@code com.ashfall.core.mixin.powah}
 * and {@link OrbInteraction} call it.
 */
public final class OrbRecipes {

    private static final int MAX_COUNT = 64;

    private OrbRecipes() {}

    /** The counts of a recipe's {@code ingredients} array, in the order of the ingredients Powah keeps (it drops empty ones). */
    public static int[] readCounts(JsonArray elements) {
        List<Integer> counts = new ArrayList<>();
        for (JsonElement element : elements) {
            if (Ingredient.fromJson(element).isEmpty()) continue;
            counts.add(countOf(element));
        }
        int[] out = new int[counts.size()];
        for (int i = 0; i < out.length; i++) out[i] = counts.get(i);
        return out;
    }

    private static int countOf(JsonElement element) {
        JsonObject object = element.isJsonObject() ? element.getAsJsonObject() : null;
        if (object == null && element.isJsonArray() && !element.getAsJsonArray().isEmpty() &&
                element.getAsJsonArray().get(0).isJsonObject()) {
            object = element.getAsJsonArray().get(0).getAsJsonObject();
        }
        if (object == null || !object.has("count")) return 1;
        return Math.max(1, Math.min(MAX_COUNT, object.get("count").getAsInt()));
    }

    /**
     * Which of a recipe's {@code ingredients} stay in the orb after the craft (a mold: {@code "nc": true}). Same order
     * and filtering as {@link #readCounts} (Powah drops empty ingredients, so the two run in step).
     */
    public static boolean[] readNc(JsonArray elements) {
        List<Boolean> kept = new ArrayList<>();
        for (JsonElement element : elements) {
            if (Ingredient.fromJson(element).isEmpty()) continue;
            kept.add(ncOf(element));
        }
        boolean[] out = new boolean[kept.size()];
        for (int i = 0; i < out.length; i++) out[i] = kept.get(i);
        return out;
    }

    private static boolean ncOf(JsonElement element) {
        JsonObject object = element.isJsonObject() ? element.getAsJsonObject() : null;
        if (object == null && element.isJsonArray() && !element.getAsJsonArray().isEmpty() &&
                element.getAsJsonArray().get(0).isJsonObject()) {
            object = element.getAsJsonArray().get(0).getAsJsonObject();
        }
        return object != null && object.has("nc") && object.get("nc").getAsBoolean();
    }

    /** Whether ingredient {@code index} stays in the orb after the craft. */
    public static boolean kept(boolean[] nc, int index) {
        return nc != null && index >= 0 && index < nc.length && nc[index];
    }

    /** How many items ingredient {@code index} takes. */
    public static int required(int[] counts, int index) {
        return counts != null && index >= 0 && index < counts.length ? Math.max(1, counts[index]) : 1;
    }

    /**
     * The orb's contents against a recipe: every filled input slot (1..) takes one ingredient it matches and holds at least
     * that ingredient's count, every ingredient is taken, and the output slot (0) is empty or holds the recipe's product with
     * room for one more craft (products stack up to 64 there until they are collected). Powah's own check, with the counts.
     */
    public static boolean matches(List<Ingredient> ingredients, int[] counts, Container inv, ItemStack result) {
        if (inv.getContainerSize() > 0 && !inv.getItem(0).isEmpty() && !hasRoom(inv.getItem(0), result)) return false;
        boolean[] used = new boolean[ingredients.size()];
        int remaining = ingredients.size();
        for (int slot = 1; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack.isEmpty()) continue;
            if (take(ingredients, counts, used, stack) < 0) return false;
            remaining--;
        }
        return remaining == 0;
    }

    /** Whether {@code product} (the output slot's contents) is the recipe's result with room for another craft of it. */
    public static boolean hasRoom(ItemStack product, ItemStack result) {
        if (result == null || result.isEmpty() || !ItemStack.isSameItemSameTags(product, result)) return false;
        return product.getCount() + result.getCount() <= Math.min(MAX_COUNT, result.getMaxStackSize());
    }

    /** The output slot after a craft: the product joins what is there (same item, room checked when the craft matched). */
    public static ItemStack addProduct(ItemStack there, ItemStack result) {
        if (there.isEmpty() || !ItemStack.isSameItemSameTags(there, result)) return result.copy();
        ItemStack sum = there.copy();
        sum.grow(result.getCount());
        return sum;
    }

    /**
     * What stays in the orb's slots after a craft: each filled input slot gives up its ingredient's count (a hopper may have
     * filled a slot with more), except the slots of ingredients the craft keeps (a mold). Index 0 keeps what it holds (the
     * caller adds the product to it).
     */
    public static ItemStack[] consume(List<Ingredient> ingredients, int[] counts, boolean[] nc, ItemStack[] slots) {
        ItemStack[] out = new ItemStack[slots.length];
        boolean[] used = new boolean[ingredients.size()];
        for (int slot = 0; slot < slots.length; slot++) {
            ItemStack stack = slots[slot];
            out[slot] = slot == 0 ? stack.copy() : ItemStack.EMPTY; // the product waits where it is
            if (slot == 0 || stack.isEmpty()) continue;
            int index = take(ingredients, counts, used, stack);
            if (index < 0) continue;
            if (kept(nc, index)) {
                out[slot] = stack.copy();
                continue;
            }
            ItemStack rest = stack.copy();
            rest.shrink(required(counts, index));
            out[slot] = rest.isEmpty() ? ItemStack.EMPTY : rest;
        }
        return out;
    }

    /** Marks the first unmatched ingredient the stack satisfies as used and returns its index; -1 for none. */
    private static int take(List<Ingredient> ingredients, int[] counts, boolean[] used, ItemStack stack) {
        for (int i = 0; i < ingredients.size(); i++) {
            if (used[i]) continue;
            if (ingredients.get(i).test(stack) && stack.getCount() >= required(counts, i)) {
                used[i] = true;
                return i;
            }
        }
        return -1;
    }

    /** The molds per recipe manager (the client's and the server's are different ones); cleared when recipes reload. */
    private static final Map<RecipeManager, Set<Item>> MOLDS = new WeakHashMap<>();

    /** Forget the cached molds (the recipes were reloaded or synced). */
    public static synchronized void invalidateMolds() {
        MOLDS.clear();
    }

    /**
     * Every item some orb recipe keeps (an ingredient with {@code nc}): the molds. Built once per recipe manager and
     * recipe load: a tooltip asks for every item of the game (a recipe viewer lists ninety thousand), so this must not look
     * at the recipes again on each call.
     */
    public static synchronized Set<Item> molds(RecipeManager manager) {
        Set<Item> cached = MOLDS.get(manager);
        if (cached != null) return cached;
        Set<Item> set = new HashSet<>();
        for (Recipe<?> recipe : manager.getRecipes()) {
            if (!(recipe instanceof OrbCounts counts)) continue;
            boolean[] nc = counts.ashfallNc();
            List<Ingredient> ingredients = recipe.getIngredients();
            for (int i = 0; i < ingredients.size() && i < nc.length; i++) {
                if (!nc[i]) continue;
                for (ItemStack stack : ingredients.get(i).getItems()) set.add(stack.getItem());
            }
        }
        MOLDS.put(manager, set);
        return set;
    }

    /** Whether the item is a mold of some orb recipe. */
    public static boolean isMold(Level level, ItemStack stack) {
        return level != null && !stack.isEmpty() && molds(level.getRecipeManager()).contains(stack.getItem());
    }

    /** Counted ingredients by source ingredient and count, shared read-only (entries vanish with their recipe). */
    private static final Map<Ingredient, Map<Integer, Ingredient>> COUNTED = new WeakHashMap<>();

    /** A copy of the ingredient whose stacks carry the count (what a recipe viewer shows). Only for concrete, client-side lists. */
    public static Ingredient withCount(Ingredient ingredient, int count) {
        if (count <= 1) return ingredient;
        synchronized (COUNTED) {
            Map<Integer, Ingredient> byCount = COUNTED.get(ingredient);
            if (byCount != null) {
                Ingredient hit = byCount.get(count);
                if (hit != null) return hit;
            }
        }
        ItemStack[] items = ingredient.getItems();
        if (items.length == 0) return ingredient;
        ItemStack[] counted = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            counted[i] = items[i].copy();
            counted[i].setCount(Math.min(count, Math.max(1, counted[i].getMaxStackSize())));
        }
        Ingredient result = Ingredient.of(counted);
        synchronized (COUNTED) {
            COUNTED.computeIfAbsent(ingredient, key -> new HashMap<>()).put(count, result);
        }
        return result;
    }
}
