package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the files of an FTB Quests quest book ({@code config/ftbquests/quests}) into a {@link QuestBook}.
 *
 * <p>Three generations of files are understood:
 * <ul>
 *   <li>up to Minecraft 1.20: SNBT, texts inside the quests, items with {@code Count} and {@code tag}</li>
 *   <li>1.21: SNBT, texts in {@code lang/<locale>.snbt}, items with {@code count} and {@code components}</li>
 *   <li>26.1 and later: JSON5, texts in several files below {@code lang/<locale>/}</li>
 * </ul>
 *
 * <p>Settings that a quest inherits from its chapter or from the whole book are resolved here, so the rest of the
 * mod never has to look them up. A file that cannot be read is reported and left out; the others still load.
 */
final class FtbQuestsReader {

    private static final Pattern OBJECT_ID = Pattern.compile("[0-9A-Fa-f]{16}");
    private static final Pattern COUNT_PREFIX = Pattern.compile("^(\\d+)x? +(\\S+)$");
    private static final String FALLBACK_LOCALE = "en_us";

    private final Map<String, String> files;
    private final String locale;
    private final List<String> problems;

    private final Map<String, Object> texts = new HashMap<>();
    private final Map<String, String> packTexts = new HashMap<>();
    private final Map<String, String> namespaceRemaps = new LinkedHashMap<>();
    private final Map<String, String> exactRemaps = new HashMap<>();
    private final Map<String, String> langRemaps = new HashMap<>();
    private final Map<String, Object> defaultGroups = new LinkedHashMap<>();
    private final Map<String, RewardTable> tables = new LinkedHashMap<>();
    private final Map<String, List<String>> idsByTag = new LinkedHashMap<>();

    // Defaults from data.snbt
    private boolean defaultConsume;
    private boolean defaultTeamReward;
    private RewardOptions.AutoClaim defaultAutoClaim = RewardOptions.AutoClaim.DISABLED;
    private String defaultShape = "circle";

    FtbQuestsReader(Map<String, String> files, String locale, List<String> problems) {
        this.files = new TreeMap<>(files);
        this.locale = locale.toLowerCase(Locale.ROOT);
        this.problems = problems;
    }

    // ------------------------------------------------------------------ files

    /** The locale a file belongs to, or null if it is not a language file. */
    @Nullable
    static String localeOf(String name) {
        String folder = name.startsWith(QuestFiles.PACK_TEXTS) ? QuestFiles.PACK_TEXTS : "lang/";
        if (!name.startsWith(folder)) {
            return null;
        }
        String rest = name.substring(folder.length());
        int slash = rest.indexOf('/');
        return (slash >= 0 ? rest.substring(0, slash) : stripEnding(rest)).toLowerCase(Locale.ROOT);
    }

    static String fallbackLocale(Map<String, String> files) {
        for (String name : List.of("data.json5", "data.json", "data.snbt")) {
            if (files.containsKey(name)) {
                try {
                    return RawData.lower(SnbtCodec.parseCompound(files.get(name)), "fallback_locale", FALLBACK_LOCALE);
                } catch (RuntimeException e) {
                    return FALLBACK_LOCALE;
                }
            }
        }
        return FALLBACK_LOCALE;
    }

    private static String stripEnding(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    private Map<String, Object> parse(String name) {
        try {
            return SnbtCodec.parseCompound(files.get(name));
        } catch (RuntimeException e) {
            problems.add(name + " cannot be read: " + e.getMessage());
            return Map.of();
        }
    }

    /** Reads {@code name} with the newest ending that exists. */
    private Map<String, Object> parseNewest(String name) {
        for (String ending : List.of(".json5", ".json", ".snbt")) {
            if (files.containsKey(name + ending)) {
                return parse(name + ending);
            }
        }
        return Map.of();
    }

    /** Names without ending of the files in a folder. After an update the old SNBT file may lie beside the new one. */
    private Set<String> namesIn(String folder) {
        Set<String> out = new java.util.TreeSet<>();
        for (String name : files.keySet()) {
            if (name.startsWith(folder)) {
                out.add(stripEnding(name));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------- book

    QuestBook read() {
        readRemap();
        String fallback = fallbackLocale(files);
        readTexts(fallback);
        if (!fallback.equals(locale)) {
            readTexts(locale);
        }

        Map<String, Object> data = parseNewest("data");
        defaultConsume = RawData.bool(data, "default_consume_items", false);
        defaultTeamReward = RawData.bool(data, "default_reward_team", false);
        RewardOptions.AutoClaim auto =
                RewardOptions.AutoClaim.byName(RawData.string(data, "default_autoclaim_rewards", "disabled"));
        defaultAutoClaim = auto == null ? RewardOptions.AutoClaim.DISABLED : auto;
        defaultShape = orDefault(RawData.string(data, "default_quest_shape", ""), "circle");
        String progression = progression(data, "flexible");

        for (String name : namesIn("reward_tables/")) {
            Map<String, Object> raw = parseNewest(name);
            if (!raw.isEmpty()) {
                readTable(raw, name.substring(name.lastIndexOf('/') + 1), objectId(raw.get("id")));
            }
        }

        List<Map<String, Object>> rawChapters = new ArrayList<>();
        Set<String> knownIds = new HashSet<>();
        for (String name : namesIn("chapters/")) {
            Map<String, Object> raw = parseNewest(name);
            String id = objectId(raw.get("id"));
            if (id.isEmpty()) {
                continue;
            }
            Map<String, Object> chapter = new LinkedHashMap<>(raw);
            chapter.putIfAbsent("filename", name.substring("chapters/".length()));
            rawChapters.add(chapter);
            knownIds.add(id);
            for (Map<String, Object> quest : RawData.maps(raw.get("quests"))) {
                knownIds.add(objectId(quest.get("id")));
                RawData.maps(quest.get("tasks")).forEach(task -> knownIds.add(objectId(task.get("id"))));
            }
            RawData.maps(raw.get("quest_links")).forEach(link -> knownIds.add(objectId(link.get("id"))));
        }
        rawChapters.sort(Comparator.comparingLong(ch -> RawData.integer(ch, "order_index", 0)));

        List<ChapterGroup> groups = readGroups(rawChapters);
        Map<String, Integer> groupOrder = new HashMap<>();
        groups.forEach(group -> groupOrder.put(group.id(), groupOrder.size()));

        List<ChapterDefinition> chapters = new ArrayList<>();
        for (Map<String, Object> raw : rawChapters) {
            chapters.add(readChapter(raw, progression, knownIds, groupOrder.keySet()));
        }
        // Chapters without a group stand above the groups.
        chapters.sort(Comparator.comparingInt(ch -> groupOrder.getOrDefault(ch.groupId(), -1)));

        BookSettings settings = new BookSettings(
                RawData.bool(data, "pause_game", false),
                RawData.bool(data, "disable_gui", false),
                RawData.string(data, "lock_message", ""),
                (int) RawData.integer(data, "detection_delay", 20),
                RawData.bool(data, "show_lock_icons", true),
                RawData.bool(data, "hide_excluded_quests", false),
                langRemaps, packTexts,
                "config/ftbquests/quests"
        );
        String title = text("0000000000000001", "title", RawData.string(data, "title", ""));
        return new QuestBook(QuestBook.SCHEMA_VERSION, orDefault(title, "Quests"), defaultShape, false, progression,
                groups, chapters, tables, idsByTag, settings);
    }

    private void readRemap() {
        if (!files.containsKey(QuestFiles.REMAP_FILE)) {
            return;
        }
        Map<String, Object> remap = parse(QuestFiles.REMAP_FILE);
        RawData.map(remap.get("namespace_remaps")).forEach((k, v) -> namespaceRemaps.put(k, String.valueOf(v)));
        RawData.map(remap.get("exact_id_remaps")).forEach((k, v) -> exactRemaps.put(k, String.valueOf(v)));
        RawData.map(remap.get("lang_key_prefix_remaps")).forEach((k, v) -> langRemaps.put(k, String.valueOf(v)));
        defaultGroups.putAll(RawData.map(remap.get("default_chapter_groups")));
    }

    private static String orDefault(String value, String def) {
        return value == null || value.isEmpty() ? def : value;
    }

    /** "default" and a missing value both mean: as the level above. */
    private static String progression(Map<String, Object> raw, String inherited) {
        String mode = RawData.lower(raw, "progression_mode", "");
        return mode.isEmpty() || mode.equals("default") ? inherited : mode;
    }

    /** Ids are 16 hex digits. Reward tables are referred to by the same number written in decimal. */
    private static String objectId(@Nullable Object raw) {
        return switch (raw) {
            case null -> "";
            case Number n -> String.format("%016X", n.longValue());
            case String s when OBJECT_ID.matcher(s).matches() -> s.toUpperCase(Locale.ROOT);
            case String s when s.startsWith("#") -> objectId(s.substring(1));
            default -> String.valueOf(raw);
        };
    }

    private void readTags(Map<String, Object> raw, String id) {
        for (String tag : RawData.strings(raw.get("tags"))) {
            idsByTag.computeIfAbsent(tag, k -> new ArrayList<>()).add(id);
        }
    }

    // ------------------------------------------------------------------ texts

    private void readTexts(String language) {
        for (String name : files.keySet()) {
            if (!language.equals(localeOf(name))) {
                continue;
            }
            if (name.startsWith(QuestFiles.PACK_TEXTS)) {
                parse(name).forEach((key, value) -> packTexts.put(key, String.valueOf(value)));
            } else {
                collectTexts("", parse(name));
            }
        }
    }

    /**
     * Collects texts under "ID.field". Keys look like {@code quest.0123456789ABCDEF.quest_desc}; whether they are
     * written in one piece or as nested objects does not matter.
     */
    private void collectTexts(String prefix, Map<String, Object> map) {
        map.forEach((key, value) -> {
            String path = prefix + key;
            if (value instanceof Map<?, ?>) {
                collectTexts(path + ".", RawData.map(value));
                return;
            }
            Matcher m = OBJECT_ID.matcher(path);
            if (m.find() && path.length() > m.end() + 1) {
                texts.put(m.group().toUpperCase(Locale.ROOT) + path.substring(m.end()), value);
            }
        });
    }

    @Nullable
    private String text(String id, String field, @Nullable String inline) {
        Object value = texts.get(id + "." + field);
        String out = value == null ? inline : String.join("\n", RawData.strings(value));
        return out == null || out.isEmpty() ? null : out;
    }

    private List<String> lines(String id, String field, @Nullable Object inline) {
        Object value = texts.get(id + "." + field);
        return RawData.strings(value == null ? inline : value);
    }

    // --------------------------------------------------------------- chapters

    private List<ChapterGroup> readGroups(List<Map<String, Object>> chapters) {
        List<ChapterGroup> groups = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> raw : RawData.maps(parseNewest("chapter_groups").get("chapter_groups"))) {
            String id = objectId(raw.get("id"));
            seen.add(id);
            groups.add(new ChapterGroup(id,
                    orDefault(text(id, "title", RawData.string(raw, "title", "")), "Unnamed Group"), groups.size()));
        }
        // A pack that ships only its chapters still gets its groups, with names from remap.json if it has any.
        List<ChapterGroup> missing = new ArrayList<>();
        for (Map<String, Object> chapter : chapters) {
            String id = objectId(chapter.get("group"));
            if (!id.isEmpty() && seen.add(id)) {
                Map<String, Object> meta = RawData.map(defaultGroups.get(id));
                missing.add(new ChapterGroup(id,
                        orDefault(text(id, "title", RawData.string(meta, "title", "")), "Chapters"),
                        (int) RawData.integer(meta, "order_index", 1000 + missing.size())));
                problems.add("Chapter group " + id + " is used but chapter_groups does not list it");
            }
        }
        missing.sort(Comparator.comparingInt(ChapterGroup::orderIndex));
        for (ChapterGroup group : missing) {
            groups.add(new ChapterGroup(group.id(), group.title(), groups.size()));
        }
        return groups;
    }

    private ChapterDefinition readChapter(Map<String, Object> raw, String bookProgression, Set<String> knownIds,
                                          Set<String> groupIds) {
        String id = objectId(raw.get("id"));
        readTags(raw, id);
        String filename = RawData.string(raw, "filename", id);
        String shape = orDefault(RawData.string(raw, "default_quest_shape", ""), defaultShape);
        String progression = progression(raw, bookProgression);
        boolean alwaysInvisible = RawData.bool(raw, "always_invisible", false);

        List<QuestDefinition> quests = new ArrayList<>();
        for (Map<String, Object> quest : RawData.maps(raw.get("quests"))) {
            quests.add(readQuest(quest, raw, shape, progression, alwaysInvisible, knownIds));
        }
        List<QuestLink> links = new ArrayList<>();
        for (Map<String, Object> link : RawData.maps(raw.get("quest_links"))) {
            links.add(new QuestLink(
                    objectId(link.get("id")),
                    objectId(link.get("linked_quest")),
                    RawData.decimal(link, "x", 0.0),
                    RawData.decimal(link, "y", 0.0),
                    orDefault(RawData.string(link, "shape", ""), shape),
                    RawData.decimal(link, "size", 1.0)
            ));
        }
        List<ChapterImage> images = new ArrayList<>();
        for (Map<String, Object> image : RawData.maps(raw.get("images"))) {
            images.add(readImage(image));
        }
        images.sort(Comparator.comparingInt(ChapterImage::order));

        String group = objectId(raw.get("group"));
        List<String> subtitle = lines(id, "chapter_subtitle", raw.get("subtitle"));
        return new ChapterDefinition(
                id, filename, groupIds.contains(group) ? group : "",
                (int) RawData.integer(raw, "order_index", 0),
                orDefault(text(id, "title", RawData.string(raw, "title", "")), "Unnamed"),
                subtitle, readIcon(raw.get("icon")), shape,
                RawData.bool(raw, "default_hide_dependency_lines", false), progression,
                quests, links, images, alwaysInvisible,
                raw.containsKey("autofocus_id") ? objectId(raw.get("autofocus_id")) : null,
                RawData.bool(raw, "disable_toast", false)
        );
    }

    private ChapterImage readImage(Map<String, Object> raw) {
        String id = objectId(raw.get("id"));
        String dependency = objectId(raw.get("dependency"));
        return new ChapterImage(
                remapId(RawData.string(raw, "image", "")),
                RawData.decimal(raw, "x", 0.0),
                RawData.decimal(raw, "y", 0.0),
                RawData.decimal(raw, "width", 1.0),
                RawData.decimal(raw, "height", 1.0),
                RawData.decimal(raw, "rotation", 0.0),
                lines(id, "hover", raw.get("hover")),
                (int) RawData.integer(raw, "color", 0xFFFFFF) & 0xFFFFFF,
                (int) Math.clamp(RawData.integer(raw, "alpha", 255), 0, 255),
                (int) RawData.integer(raw, "order", 0),
                RawData.bool(raw, "corner", false),
                RawData.string(raw, "click", ""),
                dependency.isEmpty() ? null : dependency
        );
    }

    // ----------------------------------------------------------------- quests

    private QuestDefinition readQuest(Map<String, Object> raw, Map<String, Object> chapter, String chapterShape,
                                      String chapterProgression, boolean alwaysInvisible, Set<String> knownIds) {
        String id = objectId(raw.get("id"));
        readTags(raw, id);

        List<String> dependencies = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String dep : RawData.strings(raw.get("dependencies"))) {
            String depId = objectId(dep);
            (knownIds.contains(depId) ? dependencies : missing).add(depId);
        }
        if (!missing.isEmpty()) {
            problems.add("Quest " + id + " depends on " + missing + ", which does not exist; ignored");
        }

        List<QuestTask> tasks = new ArrayList<>();
        for (Map<String, Object> task : RawData.maps(raw.get("tasks"))) {
            boolean consume = RawData.bool(task, List.of("consume_items"),
                    RawData.bool(chapter, List.of("consume_items"), defaultConsume));
            tasks.add(readTask(task, consume));
        }
        List<QuestReward> rewards = new ArrayList<>();
        Map<String, RewardOptions> options = new LinkedHashMap<>();
        for (Map<String, Object> reward : RawData.maps(raw.get("rewards"))) {
            QuestReward parsed = readReward(reward, objectId(reward.get("id")));
            rewards.add(parsed);
            options.put(parsed.id(), readRewardOptions(reward, parsed, alwaysInvisible));
        }

        return new QuestDefinition(
                id,
                RawData.decimal(raw, "x", 0.0),
                RawData.decimal(raw, "y", 0.0),
                positive(RawData.decimal(raw, "size", 0.0),
                        positive(RawData.decimal(chapter, "default_quest_size", 0.0), 1.0)),
                orDefault(RawData.string(raw, "shape", ""), chapterShape),
                text(id, "title", RawData.string(raw, "title", "")),
                text(id, "quest_subtitle", RawData.string(raw, "subtitle", "")),
                lines(id, "quest_desc", raw.get("description")),
                readIcon(raw.get("icon")),
                positive(RawData.decimal(raw, "icon_scale", 0.0), 1.0),
                dependencies, missing,
                (int) RawData.integer(raw, "min_required_dependencies", 0),
                RawData.bool(raw, "optional", false),
                RawData.bool(raw, "invisible", false),
                RawData.bool(raw, List.of("hide_dependency_lines"),
                        RawData.bool(chapter, "default_hide_dependency_lines", false)),
                RawData.bool(raw, "hide_dependent_lines", false),
                RawData.bool(raw, List.of("hide_details_until_startable"),
                        RawData.bool(chapter, "hide_quest_details_until_startable", false)),
                RawData.bool(raw, List.of("hide_until_deps_visible", "hide"),
                        RawData.bool(chapter, "hide_quest_until_deps_visible", false)),
                RawData.bool(raw, "hide_lock_icon", false),
                RawData.bool(raw, "disable_toast", false),
                RawData.bool(raw, List.of("can_repeat"),
                        RawData.bool(chapter, "default_repeatable_quest", false)),
                (int) RawData.integer(raw, "min_width", RawData.integer(chapter, "default_min_width", 0)),
                progression(raw, chapterProgression),
                tasks, rewards,
                QuestExtras.fromMap(raw, chapter, options)
        );
    }

    private static double positive(double value, double def) {
        return value > 0.0 ? value : def;
    }

    private static String typeOf(Map<String, Object> raw) {
        String type = RawData.string(raw, "type", "item");
        return type.startsWith("ftbquests:") ? type.substring("ftbquests:".length()) : type;
    }

    private QuestTask readTask(Map<String, Object> raw, boolean consume) {
        String id = objectId(raw.get("id"));
        readTags(raw, id);
        String title = text(id, "title", RawData.string(raw, "title", ""));
        QuestIcon icon = readIcon(raw.get("icon"));
        boolean optional = RawData.bool(raw, "optional_task", false);
        boolean noToast = RawData.bool(raw, "disable_toast", false);
        String type = typeOf(raw);
        return switch (type) {
            case "item" -> {
                Object item = raw.get("item");
                long count = RawData.integer(raw, "count", itemCount(item));
                yield new QuestTask.ItemTask(id, title, icon, optional, noToast,
                        readMatcher(item, dataMatch(raw)), count, consume,
                        RawData.bool(raw, "only_from_crafting", false),
                        RawData.bool(raw, "task_screen_only", false));
            }
            case "fluid" -> {
                Object fluid = raw.get("fluid");
                Map<String, Object> stack = RawData.map(fluid);
                String fluidId = stack.isEmpty() ? String.valueOf(fluid) : RawData.string(stack, "id", "minecraft:water");
                yield new QuestTask.FluidTask(id, title, icon, optional, noToast, remapId(fluidId),
                        RawData.integer(raw, "amount", RawData.integer(stack, "amount", 1000)));
            }
            case "checkmark" -> new QuestTask.CheckmarkTask(id, title, icon, optional, noToast);
            case "advancement" -> new QuestTask.AdvancementTask(id, title, icon, optional, noToast,
                    remapId(RawData.string(raw, "advancement", "")), RawData.string(raw, "criterion", null));
            case "dimension" -> new QuestTask.DimensionTask(id, title, icon, optional, noToast,
                    remapId(RawData.string(raw, "dimension", "minecraft:the_nether")));
            case "custom" -> new QuestTask.CustomTask(id, title, icon, optional, noToast,
                    orDefault(RawData.string(raw, "title", ""), id), RawData.integer(raw, "max_progress", 1));
            default -> {
                Map<String, Object> data = new LinkedHashMap<>(RawData.map(remapDeep(raw)));
                data.put("type", type);
                QuestTask.WorldTask task =
                        QuestTask.WorldTask.fromMap(id, title, icon, optional, noToast, data);
                if (task.kind() == QuestTask.WorldTask.Kind.UNKNOWN) {
                    problems.add("Task " + id + " has the type '" + type + "' of another mod; "
                            + "it can only be completed with a command");
                }
                yield task;
            }
        };
    }

    private static ItemMatcher.DataMatch dataMatch(Map<String, Object> raw) {
        String mode = RawData.lower(raw, "match_components", "");
        if (!mode.isEmpty()) {
            return switch (mode) {
                case "fuzzy" -> ItemMatcher.DataMatch.FUZZY;
                case "strict" -> ItemMatcher.DataMatch.STRICT;
                default -> ItemMatcher.DataMatch.NONE;
            };
        }
        if (!raw.containsKey("match_nbt")) {
            return ItemMatcher.DataMatch.AUTO;
        }
        if (!RawData.bool(raw, "match_nbt", false)) {
            return ItemMatcher.DataMatch.NONE;
        }
        return RawData.bool(raw, "weak_nbt_match", false)
                ? ItemMatcher.DataMatch.FUZZY : ItemMatcher.DataMatch.STRICT;
    }

    // ---------------------------------------------------------------- rewards

    private RewardOptions readRewardOptions(Map<String, Object> raw, QuestReward reward, boolean alwaysInvisible) {
        RewardOptions.AutoClaim auto = RewardOptions.AutoClaim.byName(RawData.string(raw, "auto", "default"));
        if (reward.type().equals("gamestage")) {
            auto = RewardOptions.AutoClaim.INVISIBLE;
        } else if (alwaysInvisible && (auto == null || auto == RewardOptions.AutoClaim.DISABLED)) {
            // Nobody can click a reward in a chapter that is never shown.
            auto = RewardOptions.AutoClaim.ENABLED;
        } else if (auto == null) {
            auto = defaultAutoClaim;
        }
        if (reward instanceof QuestReward.ChoiceReward) {
            auto = RewardOptions.AutoClaim.DISABLED;
        }
        return new RewardOptions(auto, readIcon(raw.get("icon")),
                RawData.bool(raw, "ignore_reward_blocking", reward.type().equals("gamestage")),
                RawData.bool(raw, "only_one", false));
    }

    private QuestReward readReward(Map<String, Object> raw, String id) {
        readTags(raw, id);
        String type = typeOf(raw);
        String title = text(id, "title", RawData.string(raw, "title", ""));
        boolean team = RawData.bool(raw, List.of("team_reward"), defaultTeamReward);
        boolean noClaimAll = type.equals("choice")
                || RawData.bool(raw, "exclude_from_claim_all", type.equals("loot"));
        return switch (type) {
            case "item" -> {
                Object item = raw.get("item");
                yield new QuestReward.ItemReward(id, title, noClaimAll, team, itemId(item), itemData(item),
                        (int) RawData.integer(raw, "count", itemCount(item)),
                        (int) RawData.integer(raw, "random_bonus", 0));
            }
            case "xp" -> new QuestReward.XpReward(id, title, noClaimAll, team,
                    (int) RawData.integer(raw, "xp", 100), 0);
            case "xp_levels" -> new QuestReward.XpReward(id, title, noClaimAll, team,
                    0, (int) RawData.integer(raw, "xp_levels", 5));
            case "random" -> new QuestReward.RandomReward(id, title, noClaimAll, team, tableOf(raw, id));
            case "loot" -> new QuestReward.LootReward(id, title, noClaimAll, team, tableOf(raw, id));
            case "choice" -> new QuestReward.ChoiceReward(id, title, noClaimAll, team, tableOf(raw, id));
            case "all_table" -> new QuestReward.AllTableReward(id, title, noClaimAll, team, tableOf(raw, id));
            default -> {
                if (!Set.of("command", "gamestage", "advancement", "toast").contains(type)) {
                    problems.add("Reward " + id + " has the type '" + type + "' of another mod; it gives nothing");
                }
                yield new QuestReward.ActionReward(id, title, noClaimAll, team, type, RawData.map(remapDeep(raw)));
            }
        };
    }

    /** The table of a reward: one of the files in reward_tables, or one written into the reward itself. */
    private String tableOf(Map<String, Object> raw, String rewardId) {
        Map<String, Object> inline = RawData.map(raw.get("table_data"));
        if (!inline.isEmpty()) {
            String id = "inline_" + rewardId;
            readTable(inline, id, id);
            return id;
        }
        String id = objectId(raw.containsKey("table_id") ? raw.get("table_id") : raw.get("table"));
        if (!tables.containsKey(id)) {
            problems.add("Reward " + rewardId + " uses the reward table " + id + ", which is not in reward_tables");
        }
        return id;
    }

    private void readTable(Map<String, Object> raw, String filename, String id) {
        List<RewardTable.Entry> entries = new ArrayList<>();
        for (Map<String, Object> entry : RawData.maps(raw.get("rewards"))) {
            String entryId = objectId(entry.get("id"));
            QuestReward reward = readReward(entry, entryId.isEmpty() ? id + "_" + entries.size() : entryId);
            double weight = RawData.decimal(entry, "weight", 1.0);
            if (reward instanceof QuestReward.ItemReward item) {
                entries.add(new RewardTable.Entry(weight, item.itemId(), item.count(), item.randomBonus(),
                        item.components(), item));
            } else {
                entries.add(new RewardTable.Entry(weight, "minecraft:air", 1, 0, Map.of(), reward));
            }
        }
        tables.put(id, new RewardTable(id, filename,
                orDefault(text(id, "title", RawData.string(raw, "title", "")), "Reward Table"),
                (int) RawData.integer(raw, "loot_size", 1),
                RawData.bool(raw, "hide_tooltip", false),
                RawData.bool(raw, "use_title", false),
                entries, false,
                RawData.decimal(raw, "empty_weight", 0.0),
                readIcon(raw.get("icon"))));
    }

    // ------------------------------------------------------------------ items

    private String remapId(String id) {
        String exact = exactRemaps.get(id);
        if (exact != null) {
            return exact;
        }
        boolean tag = id.startsWith("#");
        String bare = tag ? id.substring(1) : id;
        int colon = bare.indexOf(':');
        String namespace = colon < 0 ? null : namespaceRemaps.get(bare.substring(0, colon));
        return namespace == null ? id : (tag ? "#" : "") + namespace + bare.substring(colon);
    }

    /** Renames namespaces inside any text, such as a regular expression or item data. */
    private String remapInside(String text) {
        String out = text;
        for (Map.Entry<String, String> e : namespaceRemaps.entrySet()) {
            out = out.replaceAll("\\b" + Pattern.quote(e.getKey() + ":"), Matcher.quoteReplacement(e.getValue() + ":"));
        }
        return out;
    }

    private Object remapDeep(Object value) {
        if (namespaceRemaps.isEmpty()) {
            return value;
        }
        return switch (value) {
            case String s -> remapInside(s);
            case SnbtCodec.TypedList numbers -> numbers;
            case List<?> list -> list.stream().map(this::remapDeep).toList();
            case Map<?, ?> map -> {
                Map<String, Object> out = new LinkedHashMap<>();
                map.forEach((k, v) -> out.put(String.valueOf(k), remapDeep(v)));
                yield out;
            }
            default -> value;
        };
    }

    private String itemId(@Nullable Object raw) {
        if (raw instanceof Map<?, ?>) {
            return ItemMatcher.DataNormalizers.currentId(
                    remapId(RawData.string(RawData.map(raw), "id", "minecraft:air")));
        }
        String text = raw == null ? "minecraft:air" : String.valueOf(raw);
        Matcher m = COUNT_PREFIX.matcher(text);
        return ItemMatcher.DataNormalizers.currentId(remapId(m.matches() ? m.group(2) : text));
    }

    private static long itemCount(@Nullable Object raw) {
        if (raw instanceof Map<?, ?>) {
            Map<String, Object> map = RawData.map(raw);
            return Math.max(1, RawData.integer(map, "count", RawData.integer(map, "Count", 1)));
        }
        Matcher m = COUNT_PREFIX.matcher(String.valueOf(raw));
        return m.matches() ? Long.parseLong(m.group(1)) : 1L;
    }

    /** The components of an item, or its NBT in files of 1.20 and older. {@code ItemData} can tell them apart. */
    private Map<String, Object> itemData(@Nullable Object raw) {
        Map<String, Object> map = RawData.map(raw);
        Object data = map.containsKey("components") ? map.get("components") : map.get("tag");
        return data == null ? Map.of() : RawData.map(remapDeep(data));
    }

    @Nullable
    private QuestIcon readIcon(@Nullable Object raw) {
        if (raw == null || "".equals(raw)) {
            return null;
        }
        String id = itemId(raw);
        Map<String, Object> data = itemData(raw);
        if (id.equals("ftbquests:custom_icon")) {
            String texture = RawData.string(data, "ftbquests:icon", RawData.string(data, "Icon", ""));
            return texture.isEmpty() ? null : new QuestIcon.TextureIcon(remapId(texture));
        }
        if (id.endsWith(".png")) {
            return new QuestIcon.TextureIcon(id);
        }
        return id.equals("minecraft:air") ? null : new QuestIcon.ItemIcon(id, data, Map.of());
    }

    private ItemMatcher readMatcher(@Nullable Object raw, ItemMatcher.DataMatch match) {
        String id = itemId(raw);
        Map<String, Object> data = itemData(raw);
        if (id.startsWith("itemfilters:")) {
            return readItemFilter(id.substring("itemfilters:".length()), data, match);
        }
        if (id.startsWith("ftbfiltersystem:")) {
            return FilterExpression.parse(RawData.string(data, "ftbfiltersystem:filter", ""), this::remapId, problems);
        }
        return new ItemMatcher.ExactItem(id, data, RawData.map(RawData.map(raw).get("ForgeCaps")), match);
    }

    private ItemMatcher readItemFilter(String filter, Map<String, Object> data, ItemMatcher.DataMatch match) {
        String value = RawData.string(data, "value", "");
        return switch (filter) {
            case "tag" -> new ItemMatcher.TagMatcher(remapId(value.startsWith("#") ? value.substring(1) : value));
            case "mod" -> new ItemMatcher.ModMatcher(namespaceRemaps.getOrDefault(value, value));
            case "id_regex" -> {
                try {
                    yield new ItemMatcher.IdRegexMatcher(remapInside(value));
                } catch (java.util.regex.PatternSyntaxException e) {
                    problems.add("Item filter with a broken expression: " + value);
                    yield new ItemMatcher.UnknownMatcher("id_regex " + value);
                }
            }
            case "block" -> new ItemMatcher.BlockMatcher();
            case "or" -> new ItemMatcher.OrMatcher(readMatchers(data, match));
            case "and" -> new ItemMatcher.AndMatcher(readMatchers(data, match));
            case "not" -> new ItemMatcher.NotMatcher(readMatchers(data, match));
            case "xor" -> new ItemMatcher.OneOfMatcher(readMatchers(data, match));
            case "strong_nbt" -> new ItemMatcher.DataMatcher(RawData.map(data.get("value")), true);
            case "weak_nbt" -> new ItemMatcher.DataMatcher(RawData.map(data.get("value")), false);
            case "always_true" -> new ItemMatcher.NotMatcher(List.of());
            default -> {
                problems.add("Item filter '" + filter + "' is not supported");
                yield new ItemMatcher.UnknownMatcher(filter);
            }
        };
    }

    private List<ItemMatcher> readMatchers(Map<String, Object> data, ItemMatcher.DataMatch match) {
        return RawData.maps(data.get("items")).stream().map(item -> readMatcher(item, match)).toList();
    }
}
