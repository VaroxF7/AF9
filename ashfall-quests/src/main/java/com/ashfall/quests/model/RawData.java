package com.ashfall.quests.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lenient readers for the plain Java maps produced by {@link SnbtCodec} and by JSON.
 * Quest files written by different versions store the same value as {@code 1b}, {@code true} or {@code "true"}.
 */
public final class RawData {

    private RawData() {
    }

    public static boolean bool(Map<String, ?> map, String key, boolean def) {
        Object v = map.get(key);
        return switch (v) {
            case null -> def;
            case Boolean b -> b;
            case Number n -> n.doubleValue() != 0.0;
            case String s when s.equalsIgnoreCase("true") -> true;
            case String s when s.equalsIgnoreCase("false") -> false;
            default -> def;
        };
    }

    /** Returns the first of {@code keys} that is present; "default" counts as not present (three-way settings). */
    public static boolean bool(Map<String, ?> map, List<String> keys, boolean def) {
        for (String key : keys) {
            Object v = map.get(key);
            if (v != null && !"default".equalsIgnoreCase(String.valueOf(v))) {
                return bool(map, key, def);
            }
        }
        return def;
    }

    public static long integer(Map<String, ?> map, String key, long def) {
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s) {
            try {
                return Long.parseLong(s.trim().replaceAll("[bBsSlL]$", ""));
            } catch (NumberFormatException e) {
                return def;
            }
        }
        return def;
    }

    public static double decimal(Map<String, ?> map, String key, double def) {
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                return def;
            }
        }
        return def;
    }

    public static String string(Map<String, ?> map, String key, String def) {
        Object v = map.get(key);
        return v == null || v instanceof Map<?, ?> || v instanceof List<?> ? def : String.valueOf(v);
    }

    public static String lower(Map<String, ?> map, String key, String def) {
        return string(map, key, def).toLowerCase(Locale.ROOT);
    }

    /** A list of strings; a single string counts as a list with one entry. */
    public static List<String> strings(Object v) {
        if (v == null) {
            return List.of();
        }
        if (v instanceof List<?> list) {
            List<String> out = new ArrayList<>(list.size());
            for (Object o : list) {
                out.add(o instanceof Map<?, ?> || o instanceof List<?> ? SnbtCodec.write(o) : String.valueOf(o));
            }
            return out;
        }
        return List.of(String.valueOf(v));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object v) {
        return v instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    public static List<Map<String, Object>> maps(Object v) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (v instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?>) {
                    out.add(map(o));
                }
            }
        }
        return out;
    }
}
