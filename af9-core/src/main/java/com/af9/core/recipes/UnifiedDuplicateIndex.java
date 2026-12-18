package com.af9.core.recipes;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import org.apache.logging.log4j.LogManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Makes AlmostUnified's duplicate check fast without changing what it finds.
 * <p>
 * AlmostUnified compares every unified recipe of a type with every recipe of that type (macerator: 2537 x 9344), 50
 * million JSON comparisons in all, about 20 to 34 s of the "Preparing for world creation" screen (measured with a
 * Java Flight Recorder profile: 92 % of that step is {@code JsonCompare.matches}). Two recipes can only be duplicates
 * when {@code JsonCompare.matches} is true, and that needs every field that is not on the ignore list of the type to
 * be equal ({@code JsonElement.equals}) and the same number of such fields. So two recipes that are duplicates always
 * have the same {@link #canonical canonical key}: their non-ignored fields, written out in a fixed order. This class
 * groups the candidates by that key once, and the check then only compares a recipe with the candidates of its own
 * group, in the same order as before. A group is a superset of the recipes that match, so the result is identical.
 */
public final class UnifiedDuplicateIndex {

    /** Below this many candidates the plain loop is already fast. */
    public static final int MIN_CANDIDATES = 32;

    private static final Map<List<?>, Map<String, List<Object>>> INDEXES = new IdentityHashMap<>();

    private UnifiedDuplicateIndex() {}

    /**
     * @param candidates all recipes of one type, in the order AlmostUnified compares them
     * @param ignored the fields the type ignores
     * @param json the recipe JSON AlmostUnified compares (its unified form when it has one)
     * @param link the recipe being checked
     * @return the candidates that can match {@code link}, in their original order
     */
    public static List<Object> narrow(List<Object> candidates, Set<String> ignored, Function<Object, JsonObject> json,
            Object link) {
        if (candidates.size() < MIN_CANDIDATES) return candidates;
        Map<String, List<Object>> index;
        synchronized (INDEXES) {
            index = INDEXES.get(candidates);
        }
        if (index == null) {
            index = new LinkedHashMap<>();
            for (Object candidate : candidates) {
                index.computeIfAbsent(canonical(json.apply(candidate), ignored), k -> new ArrayList<>()).add(candidate);
            }
            synchronized (INDEXES) {
                INDEXES.put(candidates, index);
            }
        }
        List<Object> group = index.get(canonical(json.apply(link), ignored));
        return group == null ? List.of() : group;
    }

    /**
     * The entry point of {@code RecipeTransformerMixin}: AlmostUnified's {@code handleDuplicates(unified, all)} with the
     * candidate list of every recipe narrowed. It reads AlmostUnified's classes by reflection, so af9-core needs none of
     * them to compile, and an AlmostUnified update that renames something only makes it return {@code null}, which
     * means "run the original".
     *
     * @param transformer AlmostUnified's {@code RecipeTransformer}, which holds the duplicate rules
     * @return what {@code handleDuplicates} returns (a set of {@code RecipeLink.DuplicateLink}), or null for "not done"
     */
    @SuppressWarnings("unchecked")
    public static Object handleDuplicates(Object transformer, Collection<Object> unified, List<Object> all) {
        if (all.size() < MIN_CANDIDATES) return null;
        try {
            Class<?> type = transformer.getClass();
            java.lang.reflect.Field configField = type.getDeclaredField("duplicationConfig");
            configField.setAccessible(true);
            Object config = configField.get(transformer);
            java.lang.reflect.Method handleOne = null;
            for (java.lang.reflect.Method m : type.getDeclaredMethods()) {
                if (m.getName().equals("handleDuplicate") && m.getParameterCount() == 2) handleOne = m;
            }
            if (handleOne == null) return null;
            handleOne.setAccessible(true);
            Set<Object> result = new java.util.HashSet<>(unified.size());
            Function<Object, JsonObject> json = recipe -> {
                try {
                    return (JsonObject) invoke(recipe, "getActual");
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            };
            for (Object link : unified) {
                Object context = invoke(config, "getCompareContext", link);
                Object settings = invoke(context, "settings");
                Set<String> ignored = (Set<String>) invoke(settings, "getIgnoredFields");
                List<Object> candidates = narrow(all, ignored, json, link);
                boolean handled = (Boolean) handleOne.invoke(transformer, link, candidates);
                if (handled) {
                    Object duplicateLink = invoke(link, "getDuplicateLink");
                    if (duplicateLink != null) result.add(duplicateLink);
                }
            }
            return result;
        } catch (java.lang.reflect.InvocationTargetException e) {
            // the original would have thrown the same: let it, by running it
            return null;
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                LogManager.getLogger("AF9/UnifiedDuplicates").warn("duplicate index not used, full comparison instead", t);
            }
            return null;
        }
    }

    private static volatile boolean warned;

    private static Object invoke(Object target, String name, Object... args) throws ReflectiveOperationException {
        for (java.lang.reflect.Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(target, args);
            }
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + name);
    }

    /** Called when a recipe load is done. */
    public static void clear() {
        synchronized (INDEXES) {
            INDEXES.clear();
        }
    }

    /** The fields that are not ignored, in a fixed order; equal ({@code JsonElement.equals}) fields give equal text. */
    public static String canonical(JsonObject recipe, Collection<String> ignored) {
        StringBuilder out = new StringBuilder(128);
        Map<String, JsonElement> sorted = new TreeMap<>();
        for (Map.Entry<String, JsonElement> e : recipe.entrySet()) {
            if (!ignored.contains(e.getKey())) sorted.put(e.getKey(), e.getValue());
        }
        write(out, sorted);
        return out.toString();
    }

    private static void write(StringBuilder out, Map<String, JsonElement> sortedMembers) {
        out.append('{').append(sortedMembers.size());
        for (Map.Entry<String, JsonElement> e : sortedMembers.entrySet()) {
            out.append(',').append(e.getKey().length()).append(':').append(e.getKey()).append('=');
            write(out, e.getValue());
        }
        out.append('}');
    }

    private static void write(StringBuilder out, JsonElement element) {
        if (element == null || element.isJsonNull()) {
            out.append('n');
        } else if (element.isJsonObject()) {
            Map<String, JsonElement> sorted = new TreeMap<>();
            for (Map.Entry<String, JsonElement> e : element.getAsJsonObject().entrySet()) sorted.put(e.getKey(), e.getValue());
            write(out, sorted);
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            out.append('[').append(array.size());
            for (JsonElement child : array) {
                out.append(',');
                write(out, child);
            }
            out.append(']');
        } else {
            JsonPrimitive p = element.getAsJsonPrimitive();
            if (p.isNumber()) {
                // JsonPrimitive.equals compares numbers as longs when both are whole and as doubles otherwise, so
                // equal numbers always have equal double values (0.0 and -0.0 included)
                double d = p.getAsNumber().doubleValue();
                if (d == 0) d = 0.0;
                out.append('#').append(Double.doubleToLongBits(d));
            } else if (p.isBoolean()) {
                out.append(p.getAsBoolean() ? 't' : 'f');
            } else {
                String s = p.getAsString();
                out.append('s').append(s.length()).append(':').append(s);
            }
        }
    }
}
