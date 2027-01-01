package com.ashfall.quests.model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Reads the text form of an FTB Filter System filter, such as
 * {@code or(item(minecraft:stone)item_tag(c:stones))}, into an {@link ItemMatcher}.
 * Filters that stand side by side must all match.
 */
final class FilterExpression {

    private final String text;
    private final UnaryOperator<String> remap;
    private final List<String> problems;
    private int pos;

    private FilterExpression(String text, UnaryOperator<String> remap, List<String> problems) {
        this.text = text;
        this.remap = remap;
        this.problems = problems;
    }

    static ItemMatcher parse(String text, UnaryOperator<String> remap, List<String> problems) {
        FilterExpression parser = new FilterExpression(text, remap, problems);
        List<ItemMatcher> parts = parser.filters();
        if (parts.isEmpty() || parser.pos < text.length()) {
            problems.add("Item filter not understood: " + text);
            return new ItemMatcher.UnknownMatcher(text);
        }
        return parts.size() == 1 ? parts.getFirst() : new ItemMatcher.AndMatcher(parts);
    }

    private List<ItemMatcher> filters() {
        List<ItemMatcher> out = new ArrayList<>();
        while (true) {
            while (pos < text.length() && (Character.isWhitespace(text.charAt(pos)) || text.charAt(pos) == ',')) {
                pos++;
            }
            int open = text.indexOf('(', pos);
            if (pos >= text.length() || text.charAt(pos) == ')' || open < 0) {
                return out;
            }
            String name = text.substring(pos, open).trim();
            name = name.substring(name.indexOf(':') + 1);
            pos = open + 1;
            out.add(filter(name));
        }
    }

    private ItemMatcher filter(String name) {
        switch (name) {
            case "and", "or", "not", "only_one" -> {
                List<ItemMatcher> parts = filters();
                pos = Math.min(text.length(), pos + 1); // ')'
                return switch (name) {
                    case "and" -> new ItemMatcher.AndMatcher(parts);
                    case "or" -> new ItemMatcher.OrMatcher(parts);
                    case "not" -> new ItemMatcher.NotMatcher(parts);
                    default -> new ItemMatcher.OneOfMatcher(parts);
                };
            }
            default -> {
                String argument = argument();
                return switch (name) {
                    case "item" -> new ItemMatcher.ExactItem(
                            remap.apply(argument), java.util.Map.of(), java.util.Map.of(), ItemMatcher.DataMatch.NONE);
                    case "item_tag" -> new ItemMatcher.TagMatcher(remap.apply(argument));
                    case "mod" -> new ItemMatcher.ModMatcher(argument);
                    case "block" -> new ItemMatcher.BlockMatcher();
                    case "nbt", "component" -> data(argument);
                    default -> {
                        problems.add("Item filter '" + name + "' is not supported: " + text);
                        yield new ItemMatcher.UnknownMatcher(name + "(" + argument + ")");
                    }
                };
            }
        }
    }

    /** {@code fuzzy:{...}} or {@code strict:{...}}. */
    private ItemMatcher data(String argument) {
        int start = argument.indexOf('{');
        if (start >= 0) {
            try {
                return new ItemMatcher.DataMatcher(
                        SnbtCodec.parseCompound(argument.substring(start)), argument.startsWith("strict"));
            } catch (RuntimeException e) {
                // Reported below.
            }
        }
        problems.add("Item filter with data that cannot be read: " + text);
        return new ItemMatcher.UnknownMatcher(argument);
    }

    /** The text up to the bracket that closes the current filter. */
    private String argument() {
        int depth = 1;
        int start = pos;
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == '(') {
                depth++;
            } else if (c == ')' && --depth == 0) {
                return text.substring(start, pos - 1).trim();
            }
        }
        return text.substring(start).trim();
    }
}
