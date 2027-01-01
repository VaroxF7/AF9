package com.ashfall.quests.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Clean-room Java 25 SNBT (Stringified NBT) parser and serializer.
 * Supports compounds, lists, typed arrays ([B;], [I;], [L;]), numeric suffixes (b/s/l/f/d),
 * quoted and unquoted keys, escape sequences, and line/block comments. JSON and JSON5 are read by the same
 * parser, because the grammars do not contradict each other.
 */
public final class SnbtCodec {

    private static final Pattern NUMBER_PATTERN =
            Pattern.compile("^[+-]?(?:\\d+\\.\\d*|\\.\\d+|\\d+)(?:[eE][+-]?\\d+)?([bBsSlLfFdD])?$");
    private static final Pattern SIMPLE_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_.+-]+$");

    private SnbtCodec() {
    }

    public static Object parse(String text) {
        Parser p = new Parser(text);
        Object val = p.parseValue();
        p.skipWs();
        if (p.pos < p.len) {
            throw new IllegalArgumentException("Trailing SNBT content at offset " + p.pos);
        }
        return val;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseCompound(String text) {
        Object val = parse(text);
        if (!(val instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Expected SNBT compound, got " + (val == null ? "null" : val.getClass().getSimpleName()));
        }
        return (Map<String, Object>) map;
    }

    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(value, sb, 0);
        return sb.toString();
    }

    private static void writeValue(Object value, StringBuilder sb, int indent) {
        switch (value) {
            case null -> sb.append("\"\"");
            case Boolean b -> sb.append(b);
            case Byte b -> sb.append(b).append('b');
            case Short s -> sb.append(s).append('s');
            case Integer i -> sb.append(i);
            case Long l -> sb.append(l).append('L');
            case Float f -> sb.append(f).append('f');
            case Double d -> sb.append(d).append('d');
            case String s -> writeQuoted(s, sb);
            case Map<?, ?> map -> {
                sb.append('{');
                if (!map.isEmpty()) {
                    sb.append('\n');
                    int idx = 0;
                    for (Map.Entry<?, ?> e : map.entrySet()) {
                        appendIndent(sb, indent + 1);
                        String key = String.valueOf(e.getKey());
                        if (SIMPLE_KEY_PATTERN.matcher(key).matches()) {
                            sb.append(key);
                        } else {
                            writeQuoted(key, sb);
                        }
                        sb.append(": ");
                        writeValue(e.getValue(), sb, indent + 1);
                        if (++idx < map.size()) {
                            sb.append(',');
                        }
                        sb.append('\n');
                    }
                    appendIndent(sb, indent);
                }
                sb.append('}');
            }
            case List<?> list -> {
                sb.append('[');
                if (list instanceof TypedList typed) {
                    sb.append(typed.type()).append(';');
                }
                if (!list.isEmpty()) {
                    sb.append('\n');
                    for (int i = 0; i < list.size(); i++) {
                        appendIndent(sb, indent + 1);
                        writeValue(list.get(i), sb, indent + 1);
                        if (i + 1 < list.size()) {
                            sb.append(',');
                        }
                        sb.append('\n');
                    }
                    appendIndent(sb, indent);
                }
                sb.append(']');
            }
            default -> writeQuoted(String.valueOf(value), sb);
        }
    }

    private static void appendIndent(StringBuilder sb, int level) {
        for (int i = 0; i < level; i++) {
            sb.append('\t');
        }
    }

    private static void writeQuoted(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        sb.append('"');
    }

    /** A list written as {@code [I; ...]}, {@code [B; ...]} or {@code [L; ...]}. Equal to a plain list with the same content. */
    public static final class TypedList extends ArrayList<Object> {
        private final char type;

        TypedList(char type) {
            this.type = type;
        }

        public char type() {
            return type;
        }
    }

    private static final class Parser {
        final String text;
        final int len;
        int pos;

        Parser(String text) {
            this.text = text;
            this.len = text.length();
        }

        void skipWs() {
            while (pos < len) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == ',' || c == '\uFEFF') {
                    pos++;
                } else if (c == '#' || (c == '/' && pos + 1 < len && text.charAt(pos + 1) == '/')) {
                    while (pos < len && text.charAt(pos) != '\n') {
                        pos++;
                    }
                } else if (c == '/' && pos + 1 < len && text.charAt(pos + 1) == '*') {
                    pos += 2;
                    int end = text.indexOf("*/", pos);
                    if (end < 0) {
                        throw new IllegalArgumentException("Unterminated block comment");
                    }
                    pos = end + 2;
                } else {
                    break;
                }
            }
        }

        Object parseValue() {
            skipWs();
            if (pos >= len) {
                throw new IllegalArgumentException("Unexpected EOF in SNBT");
            }
            char c = text.charAt(pos);
            if (c == '{') return parseCompound();
            if (c == '[') return parseList();
            if (c == '"' || c == '\'') return parseString(c);
            return parsePrimitive();
        }

        Map<String, Object> parseCompound() {
            pos++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            while (true) {
                skipWs();
                if (pos >= len) {
                    throw new IllegalArgumentException("Unterminated SNBT compound");
                }
                if (text.charAt(pos) == '}') {
                    pos++;
                    return map;
                }
                String key = parseKey();
                skipWs();
                if (pos >= len || text.charAt(pos) != ':') {
                    throw new IllegalArgumentException("Expected ':' after key '" + key + "' at offset " + pos);
                }
                pos++;
                Object value = parseValue();
                if (value != null) {
                    map.put(key, value);
                }
            }
        }

        List<Object> parseList() {
            pos++; // '['
            skipWs();
            char typed = 0;
            if (pos + 1 < len
                    && (text.charAt(pos) == 'B' || text.charAt(pos) == 'I' || text.charAt(pos) == 'L')
                    && text.charAt(pos + 1) == ';') {
                typed = text.charAt(pos);
                pos += 2;
            }
            List<Object> list = typed == 0 ? new ArrayList<>() : new TypedList(typed);
            while (true) {
                skipWs();
                if (pos >= len) {
                    throw new IllegalArgumentException("Unterminated SNBT list");
                }
                if (text.charAt(pos) == ']') {
                    pos++;
                    return list;
                }
                list.add(parseValue());
            }
        }

        String parseKey() {
            skipWs();
            char c = text.charAt(pos);
            if (c == '"' || c == '\'') {
                return parseString(c);
            }
            int start = pos;
            while (pos < len) {
                char ch = text.charAt(pos);
                if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == '+' || ch == '-') {
                    pos++;
                } else {
                    break;
                }
            }
            if (pos == start) {
                throw new IllegalArgumentException("Empty SNBT key at offset " + pos);
            }
            return text.substring(start, pos);
        }

        String parseString(char quote) {
            pos++;
            StringBuilder sb = new StringBuilder();
            while (pos < len) {
                char c = text.charAt(pos++);
                if (c == '\\') {
                    if (pos >= len) {
                        throw new IllegalArgumentException("Unterminated escape in SNBT string");
                    }
                    char esc = text.charAt(pos++);
                    switch (esc) {
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case '\n' -> {
                            // JSON5: the text goes on in the next line
                        }
                        case '\r' -> {
                            if (pos < len && text.charAt(pos) == '\n') {
                                pos++;
                            }
                        }
                        case 'u' -> {
                            if (pos + 4 <= len) {
                                sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                                pos += 4;
                            }
                        }
                        default -> sb.append(esc);
                    }
                } else if (c == quote) {
                    return sb.toString();
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated SNBT string");
        }

        Object parsePrimitive() {
            int start = pos;
            while (pos < len) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n'
                        || c == ',' || c == ']' || c == '}' || c == '[' || c == '{' || c == ':' || c == '"') {
                    break;
                }
                pos++;
            }
            String raw = text.substring(start, pos);
            if ("true".equals(raw)) return Boolean.TRUE;
            if ("false".equals(raw)) return Boolean.FALSE;
            if ("null".equals(raw)) return null;
            if (raw.isEmpty()) {
                throw new IllegalArgumentException("Unexpected '" + text.charAt(pos) + "' at offset " + pos);
            }
            try {
                return parseNumberOrText(raw);
            } catch (NumberFormatException e) {
                return raw; // looks like a number but does not fit, such as 300b
            }
        }

        private static Object parseNumberOrText(String raw) {
            var matcher = NUMBER_PATTERN.matcher(raw);
            if (matcher.matches()) {
                String suffix = matcher.group(1);
                String numPart = suffix != null ? raw.substring(0, raw.length() - 1) : raw;
                if (suffix != null) {
                    return switch (Character.toLowerCase(suffix.charAt(0))) {
                        case 'b' -> Byte.parseByte(numPart);
                        case 's' -> Short.parseShort(numPart);
                        case 'l' -> Long.parseLong(numPart);
                        case 'f' -> Float.parseFloat(numPart);
                        case 'd' -> Double.parseDouble(numPart);
                        default -> Long.parseLong(numPart);
                    };
                }
                if (numPart.contains(".") || numPart.contains("e") || numPart.contains("E")) {
                    return Double.parseDouble(numPart);
                }
                long l = Long.parseLong(numPart);
                if (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
                    return (int) l;
                }
                return l;
            }
            return raw;
        }
    }
}
