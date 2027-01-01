package com.ashfall.core.recipes;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * What KubeJS's {@code event.remove({...})} did, in Java: recipes of other mods, of GregTech and of the base pack that
 * Ashfall replaces. A filter is a set of conditions that must all hold (id, id pattern, mod, type, output, input), each
 * condition a list of alternatives. It runs when all recipes are there ({@link com.ashfall.core.AshfallAddon#editRecipes})
 * and never removes a recipe Ashfall itself registered ({@link #protect}): a removal meant the old recipe, not the new one.
 */
public final class Removals {

    private static final Logger LOGGER = LogManager.getLogger("Ashfall/Removals");
    private static final List<Filter> FILTERS = new ArrayList<>();
    private static final Set<Identifier> PROTECTED = new HashSet<>();

    private Removals() {}

    /** Recipe ids Ashfall registered: a removal never touches them. */
    public static void protect(Identifier id) {
        PROTECTED.add(id);
    }

    /** Edits of the recipes (what KubeJS's forEachRecipe did): run after the removals, in the order registered. */
    private static final List<Consumer<Recipes>> TRANSFORMS = new ArrayList<>();

    /** Forgets the last load's filters and edits: every load registers them again. */
    static void reset() {
        FILTERS.clear();
        TRANSFORMS.clear();
        PROTECTED.clear();
    }

    public static void transform(Consumer<Recipes> edit) {
        TRANSFORMS.add(edit);
    }

    public static Filter filter() {
        return new Filter();
    }

    public static final class Filter {

        private List<String> ids;
        private List<Pattern> idPatterns;
        private List<String> mods;
        private List<String> types;
        private List<String> outputs;
        private List<String> inputs;

        public Filter id(String... v) {
            ids = List.of(v);
            return this;
        }

        /** A regular expression the whole id must match. */
        public Filter idRegex(String regex) {
            idPatterns = List.of(Pattern.compile(regex));
            return this;
        }

        public Filter mod(String... v) {
            mods = List.of(v);
            return this;
        }

        public Filter type(String... v) {
            types = List.of(v);
            return this;
        }

        public Filter output(String... v) {
            outputs = List.of(v);
            return this;
        }

        public Filter input(String... v) {
            inputs = List.of(v);
            return this;
        }

        @Override
        public String toString() {
            StringBuilder text = new StringBuilder();
            if (ids != null) text.append("id ").append(ids).append(' ');
            if (idPatterns != null) text.append("id like ").append(idPatterns).append(' ');
            if (mods != null) text.append("mod ").append(mods).append(' ');
            if (types != null) text.append("type ").append(types).append(' ');
            if (outputs != null) text.append("output ").append(outputs).append(' ');
            if (inputs != null) text.append("input ").append(inputs);
            return text.toString().trim();
        }

        /** Registers the filter (it applies at the next recipe load). */
        public void remove() {
            if (ids == null && idPatterns == null && mods == null && types == null && outputs == null && inputs == null) {
                LOGGER.error("an empty removal filter was ignored");
                return;
            }
            FILTERS.add(this);
        }

        boolean matches(Identifier id, Recipe<?> recipe, DynamicOps<JsonElement> ops) {
            if (PROTECTED.contains(id)) return false;
            if (ids != null && !ids.contains(id.toString())) return false;
            if (idPatterns != null && idPatterns.stream().noneMatch(p -> p.matcher(id.toString()).matches())) return false;
            if (mods != null && !mods.contains(id.getNamespace())) return false;
            if (types != null && !types.contains(typeOf(recipe))) return false;
            if (outputs == null && inputs == null) return true;
            JsonObject json = jsonOf(recipe, ops);
            if (outputs != null && !mentions(json, OUTPUT_KEYS, outputs)) return false;
            return inputs == null || mentions(json, INPUT_KEYS, inputs);
        }
    }

    /** A recipe's type as data packs write it; for GregTech's recipes the machine's. */
    static String typeOf(Recipe<?> recipe) {
        if (recipe instanceof GTRecipe gt) return gt.recipeType.id.toString();
        return String.valueOf(BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()));
    }

    /** The recipes written as JSON for this load's filters: most are asked for more than once. */
    private static final Map<Recipe<?>, JsonObject> JSON = new java.util.IdentityHashMap<>();

    private static JsonObject jsonOf(Recipe<?> recipe, DynamicOps<JsonElement> ops) {
        return JSON.computeIfAbsent(recipe, r -> Recipe.DIRECT_CODEC.encodeStart(ops, r).result()
                .filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject).orElseGet(JsonObject::new));
    }

    private static final Set<String> OUTPUT_KEYS = Set.of("result", "results", "output", "outputs");
    private static final Set<String> INPUT_KEYS = Set.of("ingredient", "ingredients", "input", "inputs", "key", "base",
            "addition", "template");

    /** Does a subtree under one of the keys name one of the wanted items (a tag as {@code #tag})? */
    private static boolean mentions(JsonObject recipe, Set<String> keys, List<String> wanted) {
        for (String key : keys) {
            if (recipe.has(key) && scan(recipe.get(key), wanted)) return true;
        }
        return false;
    }

    private static boolean scan(JsonElement e, List<String> wanted) {
        if (e == null || e.isJsonNull()) return false;
        if (e.isJsonPrimitive()) return e.getAsJsonPrimitive().isString() && wanted.contains(e.getAsString());
        if (e.isJsonArray()) {
            for (JsonElement c : (JsonArray) e) if (scan(c, wanted)) return true;
            return false;
        }
        for (Map.Entry<String, JsonElement> entry : e.getAsJsonObject().entrySet()) {
            JsonElement value = entry.getValue();
            if (entry.getKey().equals("tag") && value.isJsonPrimitive()) {
                if (wanted.contains("#" + value.getAsString())) return true;
            } else if (scan(value, wanted)) {
                return true;
            }
        }
        return false;
    }

    /** Every recipe of the game, as the edits see it. */
    public record Recipes(Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> map) {

        public GTRecipe gt(String id) {
            RecipeHolder<?> holder = map.get(key(Identifier.parse(id)));
            return holder != null && holder.value() instanceof GTRecipe recipe ? recipe : null;
        }

        /** The ids of a GregTech recipe type's recipes, sorted. */
        public List<Identifier> ofType(String type) {
            return map.values().stream().filter(h -> h.value() instanceof GTRecipe r && r.recipeType.id.toString().equals(type))
                    .map(h -> h.id().identifier()).sorted().toList();
        }

        public void put(GTRecipe recipe) {
            map.put(key(recipe.getId()), new RecipeHolder<>(key(recipe.getId()), recipe));
        }

        public void remove(Identifier id) {
            map.remove(key(id));
        }

        private static ResourceKey<Recipe<?>> key(Identifier id) {
            return ResourceKey.create(Registries.RECIPE, id);
        }
    }

    /** Removes every matching recipe and makes the edits. */
    public static void apply(Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipes, HolderLookup.Provider registries) {
        dump("before", recipes, registries);
        long start = System.currentTimeMillis();
        applyFilters(recipes, registries.createSerializationContext(JsonOps.INSTANCE));
        Recipes view = new Recipes(recipes);
        for (Consumer<Recipes> edit : TRANSFORMS) {
            try {
                edit.accept(view);
            } catch (RuntimeException e) {
                LOGGER.error("a recipe edit failed", e);
            }
        }
        LOGGER.info("Ashfall's recipe edits took {} ms", System.currentTimeMillis() - start);
        dump("after", recipes, registries);
    }

    /** With {@code -Dashfall.dumpRecipes=folder}: every recipe as {@code id<tab>json}, before and after the edits. */
    private static void dump(String name, Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipes, HolderLookup.Provider registries) {
        String folder = System.getProperty("ashfall.dumpRecipes");
        if (folder == null) return;
        var ops = registries.createSerializationContext(JsonOps.INSTANCE);
        try (var out = java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of(folder, "recipes-" + name + ".tsv"))) {
            for (RecipeHolder<?> holder : recipes.values()) {
                out.write(holder.id().identifier() + "\t" + Recipe.DIRECT_CODEC.encodeStart(ops, holder.value()).result()
                        .map(JsonElement::toString).orElse("?") + "\n");
            }
        } catch (java.io.IOException e) {
            LOGGER.error("could not write the recipe list", e);
        }
    }

    private static void applyFilters(Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipes, DynamicOps<JsonElement> ops) {
        if (FILTERS.isEmpty()) return;
        int before = recipes.size();
        int[] perFilter = new int[FILTERS.size()];
        recipes.values().removeIf(holder -> {
            for (int i = 0; i < FILTERS.size(); i++) {
                if (FILTERS.get(i).matches(holder.id().identifier(), holder.value(), ops)) {
                    perFilter[i]++;
                    return true;
                }
            }
            return false;
        });
        JSON.clear();
        LOGGER.info("Ashfall removed {} recipes with {} filters ({} filters matched nothing)", before - recipes.size(),
                FILTERS.size(), java.util.Arrays.stream(perFilter).filter(n -> n == 0).count());
        for (int i = 0; i < perFilter.length; i++) {
            if (perFilter[i] == 0) LOGGER.log(net.neoforged.fml.loading.FMLEnvironment.isProduction() ? org.apache.logging.log4j.Level.DEBUG : org.apache.logging.log4j.Level.INFO, "matched nothing: {}", FILTERS.get(i));
        }
    }
}
