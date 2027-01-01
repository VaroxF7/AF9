package com.ashfall.quests.client;

import com.ashfall.quests.model.BookSettings;
import com.ashfall.quests.model.QuestFiles;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the texts of a quest book into what is shown: translation keys in curly brackets, colour codes with '&',
 * whole lines written as JSON, pictures and page breaks.
 */
final class QuestText {

    /** Runs a click on a link to another quest; {@link QuestBookScreen} catches it before it becomes a command. */
    static final String OPEN_COMMAND = "/ashfall_quests open_book ";

    private static final Pattern PICTURE = Pattern.compile("\\{image:\\s*([^ }]+)\\s*([^}]*)}");
    private static final Pattern PROPERTY = Pattern.compile("([a-z_]+):(\\S+)");
    private static final String PAGE_BREAK = "{@pagebreak}";
    private static final int MAX_NESTED_KEYS = 4;

    sealed interface Block {
        record Text(Component text) implements Block {
        }

        /** @param align -1 left, 0 centre, 1 right */
        record Picture(Identifier texture, int width, int height, int align, boolean fit) implements Block {
        }
    }

    private QuestText() {
    }

    // -------------------------------------------------------------- translations

    /** Replaces all {@code {translation.key}} in a text. A key without translation is shown as it is. */
    static String resolve(@Nullable String raw) {
        String text = raw == null ? "" : raw;
        for (int i = 0; i < MAX_NESTED_KEYS && text.indexOf('{') >= 0; i++) {
            Matcher m = QuestFiles.TEXT_KEY.matcher(text);
            String next = m.replaceAll(found -> Matcher.quoteReplacement(translate(found.group(1))));
            if (next.equals(text)) {
                break;
            }
            text = next;
        }
        // Language files of packs often have line breaks as two characters.
        return text.replace("\\n", "\n");
    }

    private static String translate(String key) {
        BookSettings settings = AshfallQuestsClientState.book().settings();
        String renamed = key;
        for (Map.Entry<String, String> prefix : settings.langRemaps().entrySet()) {
            if (key.startsWith(prefix.getKey())) {
                renamed = prefix.getValue() + key.substring(prefix.getKey().length());
            }
        }
        Language game = Language.getInstance();
        for (String candidate : List.of(renamed, key)) {
            if (game.has(candidate)) {
                return game.getOrDefault(candidate);
            }
        }
        return settings.texts().getOrDefault(renamed, settings.texts().getOrDefault(key, key));
    }

    // ---------------------------------------------------------------- formatting

    static MutableComponent format(@Nullable String raw) {
        String text = resolve(raw);
        String trimmed = text.strip();
        if (trimmed.startsWith("{\"") || trimmed.startsWith("[") && trimmed.endsWith("]")) {
            Component parsed = parseJson(trimmed);
            if (parsed != null) {
                return parsed.copy();
            }
        }
        return parseCodes(text);
    }

    private static MutableComponent parseCodes(String text) {
        MutableComponent out = Component.empty();
        StringBuilder run = new StringBuilder();
        Style style = Style.EMPTY;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : 0;
            if (c == '\\' && next == '&') {
                run.append('&');
                i++;
                continue;
            }
            Style changed = null;
            int skip = 0;
            if (c == '&' || c == '\u00A7') {
                ChatFormatting code = ChatFormatting.getByCode(next);
                if (code != null) {
                    changed = style.applyLegacyFormat(code);
                    skip = 1;
                } else if (next == '#' && text.length() >= i + 8) {
                    TextColor color = TextColor.parseColor(text.substring(i + 1, i + 8)).result().orElse(null);
                    if (color != null) {
                        changed = Style.EMPTY.withColor(color);
                        skip = 7;
                    }
                }
            }
            if (changed == null) {
                run.append(c);
                continue;
            }
            if (!run.isEmpty()) {
                out.append(Component.literal(run.toString()).setStyle(style));
                run.setLength(0);
            }
            style = changed;
            i += skip;
        }
        if (!run.isEmpty()) {
            out.append(Component.literal(run.toString()).setStyle(style));
        }
        return out;
    }

    @Nullable
    private static Component parseJson(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        try {
            JsonElement json = modernize(JsonParser.parseString(text));
            return ComponentSerialization.CODEC
                    .parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
                    .result().orElse(null);
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException e) {
            return null;
        }
    }

    /** Minecraft 1.21.5 renamed the fields for clicks and hovering; quest books are older than that. */
    private static JsonElement modernize(JsonElement json) {
        if (json instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(element -> out.add(modernize(element)));
            return out;
        }
        if (!(json instanceof JsonObject object)) {
            return json;
        }
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            switch (entry.getKey()) {
                case "clickEvent", "click_event" -> {
                    JsonObject click = modernClick(entry.getValue().getAsJsonObject());
                    if (click != null) {
                        out.add("click_event", click);
                    }
                }
                case "hoverEvent", "hover_event" -> out.add("hover_event",
                        modernHover(entry.getValue().getAsJsonObject()));
                default -> out.add(entry.getKey(), modernize(entry.getValue()));
            }
        }
        return out;
    }

    @Nullable
    private static JsonObject modernClick(JsonObject old) {
        if (!old.has("action")) {
            return null;
        }
        String action = old.get("action").getAsString();
        if (!old.has("value")) {
            return old;
        }
        String value = old.get("value").getAsString();
        JsonObject out = new JsonObject();
        out.addProperty("action", action);
        switch (action) {
            case "open_url" -> out.addProperty("url", value);
            case "run_command", "suggest_command" -> out.addProperty("command", value);
            case "copy_to_clipboard" -> out.addProperty("value", value);
            case "change_page" -> {
                // In a quest book the page is the id of a quest or chapter.
                out.addProperty("action", "run_command");
                out.addProperty("command", OPEN_COMMAND + value);
            }
            default -> {
                return null;
            }
        }
        return out;
    }

    private static JsonObject modernHover(JsonObject old) {
        JsonElement content = old.has("contents") ? old.get("contents") : old.get("value");
        String action = old.has("action") ? old.get("action").getAsString() : "show_text";
        if (!old.has("contents") && !action.equals("show_text") || content == null) {
            return old;
        }
        JsonObject out = new JsonObject();
        out.addProperty("action", action);
        if (action.equals("show_text")) {
            out.add("value", modernize(content));
        } else if (content instanceof JsonObject fields) {
            fields.entrySet().forEach(field -> out.add(field.getKey(), field.getValue()));
        } else {
            out.add("id", new JsonPrimitive(content.getAsString()));
        }
        return out;
    }

    // --------------------------------------------------------------- descriptions

    /** The pages of a description. */
    static List<List<Block>> pages(List<String> lines) {
        List<List<Block>> pages = new ArrayList<>();
        List<Block> page = new ArrayList<>();
        pages.add(page);
        for (String raw : lines) {
            // A translation may bring line breaks, pictures and page breaks of its own.
            for (String line : resolve(raw).split("\n", -1)) {
                if (line.strip().equals(PAGE_BREAK)) {
                    page = new ArrayList<>();
                    pages.add(page);
                    continue;
                }
                Matcher m = PICTURE.matcher(line);
                int end = 0;
                while (m.find()) {
                    addText(page, line.substring(end, m.start()));
                    Block.Picture picture = picture(m.group(1), m.group(2));
                    if (picture != null) {
                        page.add(picture);
                    }
                    end = m.end();
                }
                if (end == 0) {
                    page.add(new Block.Text(format(line)));
                } else {
                    addText(page, line.substring(end));
                }
            }
        }
        return pages;
    }

    private static void addText(List<Block> page, String text) {
        if (!text.isBlank()) {
            page.add(new Block.Text(format(text)));
        }
    }

    @Nullable
    private static Block.Picture picture(String texture, String properties) {
        Identifier id = Identifier.tryParse(texture);
        if (id == null) {
            return null;
        }
        int width = 100;
        int height = 100;
        int align = 0;
        boolean fit = false;
        Matcher m = PROPERTY.matcher(properties);
        while (m.find()) {
            String value = m.group(2).toLowerCase(Locale.ROOT);
            try {
                switch (m.group(1)) {
                    case "width" -> width = Math.clamp(Integer.parseInt(value), 1, 4096);
                    case "height" -> height = Math.clamp(Integer.parseInt(value), 1, 4096);
                    case "align" -> align = value.equals("left") || value.equals("0") ? -1
                            : value.equals("right") || value.equals("2") ? 1 : 0;
                    case "fit" -> fit = value.equals("true");
                    default -> {
                    }
                }
            } catch (NumberFormatException ignored) {
                // The default stays.
            }
        }
        return new Block.Picture(id, width, height, align, fit);
    }
}
