package com.ashfall.quests.model;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The unparsed files of a quest book. The server reads them once, parses them for itself and sends the same
 * files to the players, whose game parses them in its own language.
 *
 * @param format where the files come from and how they are parsed
 * @param files  path relative to the quest folder, with '/' as separator, to content
 */
public record QuestFiles(Format format, Map<String, String> files) {

    /** Key under which {@code config/ashfall_quests/remap.json} travels with the FTB Quests files. */
    public static final String REMAP_FILE = "@remap.json";

    /** Folder for the texts a pack keeps outside of its quest files. */
    static final String PACK_TEXTS = "@texts/";

    /** A translation key inside a text, in curly brackets. */
    public static final Pattern TEXT_KEY = Pattern.compile("\\{([A-Za-z0-9_.:-]+)}");

    private static final Pattern LANG_FILE = Pattern.compile("[^/]+/lang/([A-Za-z_]+)\\.json");

    public enum Format {
        /** {@code config/ftbquests/quests}, as written by FTB Quests itself. */
        FTB_QUESTS,
        /** {@code config/ashfall_quests}, as written by {@code tools/quests/import_ftb_snbt.py}. */
        ASHFALL_JSON,
        NONE
    }

    public QuestFiles {
        files = Map.copyOf(files);
    }

    public static final QuestFiles EMPTY = new QuestFiles(Format.NONE, Map.of());

    /**
     * Finds the quest book of an instance. The files of FTB Quests win, so a pack only has to put its
     * {@code ftbquests} folder into {@code config}.
     */
    public static QuestFiles find(Path configDir) throws IOException {
        Path own = configDir.resolve("ashfall_quests");
        Path ftb = configDir.resolve("ftbquests").resolve("quests");
        Map<String, String> files = readFolder(ftb, ".snbt", ".json5", ".json");
        if (files.keySet().stream().anyMatch(name -> name.startsWith("chapters/"))) {
            Path remap = own.resolve("remap.json");
            if (Files.isRegularFile(remap)) {
                files.put(REMAP_FILE, Files.readString(remap, StandardCharsets.UTF_8));
            }
            files.putAll(readPackTexts(configDir.toAbsolutePath().getParent().resolve("kubejs/assets"), files));
            return new QuestFiles(Format.FTB_QUESTS, files);
        }
        files = readFolder(own, ".json");
        return files.containsKey("book.json") ? new QuestFiles(Format.ASHFALL_JSON, files) : EMPTY;
    }

    /**
     * Many packs write only translation keys such as {@code {pack.quest.title}} into their quests and keep the texts
     * in the KubeJS folder. Those texts are taken from there, so the book is readable without KubeJS as well.
     */
    private static Map<String, String> readPackTexts(Path assets, Map<String, String> questFiles) throws IOException {
        Map<String, String> out = new TreeMap<>();
        if (!Files.isDirectory(assets)) {
            return out;
        }
        Set<String> wanted = new HashSet<>();
        for (String text : questFiles.values()) {
            Matcher m = TEXT_KEY.matcher(text);
            while (m.find()) {
                wanted.add(m.group(1));
            }
        }
        Map<String, JsonObject> byLocale = new TreeMap<>();
        for (Map.Entry<String, String> file : readFolder(assets, ".json").entrySet()) {
            Matcher m = LANG_FILE.matcher(file.getKey());
            if (!m.matches()) {
                continue;
            }
            try {
                JsonParser.parseString(file.getValue()).getAsJsonObject().entrySet().forEach(entry -> {
                    if (wanted.contains(entry.getKey()) && entry.getValue().isJsonPrimitive()) {
                        byLocale.computeIfAbsent(m.group(1).toLowerCase(Locale.ROOT), k -> new JsonObject())
                                .add(entry.getKey(), entry.getValue());
                    }
                });
            } catch (JsonParseException | IllegalStateException ignored) {
                // A broken language file is not the quest book's business.
            }
        }
        byLocale.forEach((locale, texts) -> out.put(PACK_TEXTS + locale + ".json", texts.toString()));
        return out;
    }

    static Map<String, String> readFolder(Path root, String... endings) throws IOException {
        Map<String, String> out = new TreeMap<>();
        if (!Files.isDirectory(root)) {
            return out;
        }
        List<Path> paths;
        try (Stream<Path> stream = Files.walk(root)) {
            paths = stream.filter(Files::isRegularFile).toList();
        }
        for (Path path : paths) {
            String name = root.relativize(path).toString().replace('\\', '/');
            for (String ending : endings) {
                if (name.endsWith(ending)) {
                    out.put(name, new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
                    break;
                }
            }
        }
        return out;
    }

    /** The files needed to show the book in {@code locale}: everything but the other languages. */
    public QuestFiles forLocale(String locale) {
        if (format != Format.FTB_QUESTS) {
            return this;
        }
        String fallback = FtbQuestsReader.fallbackLocale(files);
        Map<String, String> out = new TreeMap<>();
        files.forEach((name, text) -> {
            String lang = FtbQuestsReader.localeOf(name);
            if (lang == null || lang.equals(locale) || lang.equals(fallback)) {
                out.put(name, text);
            }
        });
        return new QuestFiles(format, out);
    }

    public QuestBook parse(String locale, List<String> problems) {
        return switch (format) {
            case FTB_QUESTS -> new FtbQuestsReader(files, locale, problems).read();
            case ASHFALL_JSON -> QuestBookJsonCodec.read(files);
            case NONE -> QuestBook.empty();
        };
    }

    // ------------------------------------------------------------ for the network

    /** All files in one compressed block. */
    public byte[] pack() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeUTF(format.name());
            out.writeInt(files.size());
            for (Map.Entry<String, String> file : files.entrySet()) {
                out.writeUTF(file.getKey());
                byte[] text = file.getValue().getBytes(StandardCharsets.UTF_8);
                out.writeInt(text.length);
                out.write(text);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    public static QuestFiles unpack(byte[] packed) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(packed)))) {
            Format format = Format.valueOf(in.readUTF());
            int count = in.readInt();
            Map<String, String> files = new TreeMap<>();
            for (int i = 0; i < count; i++) {
                String name = in.readUTF();
                files.put(name, new String(in.readNBytes(in.readInt()), StandardCharsets.UTF_8));
            }
            return new QuestFiles(format, files);
        }
    }
}
