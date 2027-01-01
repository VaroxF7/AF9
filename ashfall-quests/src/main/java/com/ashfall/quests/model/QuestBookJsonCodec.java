package com.ashfall.quests.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Codec-compatible JSON loader & writer for {@link QuestBook}, {@link ChapterDefinition},
 * and {@link RewardTable} stored under {@code config/ashfall_quests/}.
 */
public final class QuestBookJsonCodec {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private QuestBookJsonCodec() {
    }

    public static QuestBook loadFromDirectory(Path rootDir) throws IOException {
        return read(QuestFiles.readFolder(rootDir, ".json"));
    }

    /**
     * @param files relative path, such as {@code chapters/oil.json}, to content
     */
    public static QuestBook read(Map<String, String> files) {
        String bookText = files.get("book.json");
        if (bookText == null) {
            return QuestBook.empty();
        }
        JsonObject bookJson = JsonParser.parseString(bookText).getAsJsonObject();

        List<ChapterGroup> groups = new ArrayList<>();
        if (bookJson.has("chapter_groups") && bookJson.get("chapter_groups").isJsonArray()) {
            for (JsonElement el : bookJson.getAsJsonArray("chapter_groups")) {
                JsonObject obj = el.getAsJsonObject();
                groups.add(new ChapterGroup(
                        getString(obj, "id", ""),
                        getString(obj, "title", ""),
                        getInt(obj, "order_index", groups.size())
                ));
            }
        }

        // Chapters in book.json order, then any others by name
        Map<String, String> chapterFiles = new TreeMap<>();
        Map<String, RewardTable> rewardTables = new LinkedHashMap<>();
        new TreeMap<>(files).forEach((path, text) -> {
            if (path.startsWith("chapters/")) {
                chapterFiles.put(path.substring("chapters/".length(), path.length() - ".json".length()), text);
            } else if (path.startsWith("reward_tables/")) {
                RewardTable rt = parseRewardTable(JsonParser.parseString(text).getAsJsonObject());
                rewardTables.put(rt.id(), rt);
            }
        });
        List<ChapterDefinition> chapters = new ArrayList<>();
        for (String name : getStringList(bookJson, "chapters")) {
            String text = chapterFiles.remove(name);
            if (text != null) {
                chapters.add(parseChapter(JsonParser.parseString(text).getAsJsonObject()));
            }
        }
        for (String text : chapterFiles.values()) {
            chapters.add(parseChapter(JsonParser.parseString(text).getAsJsonObject()));
        }

        return new QuestBook(
                getInt(bookJson, "schema_version", QuestBook.SCHEMA_VERSION),
                getString(bookJson, "title", "Ashfall Quest Book"),
                getString(bookJson, "default_quest_shape", "circle"),
                getBool(bookJson, "default_hide_dependency_lines", false),
                getString(bookJson, "progression_mode", "flexible"),
                groups,
                chapters,
                rewardTables
        );
    }

    public static void saveToDirectory(QuestBook book, Path rootDir) throws IOException {
        Path chaptersDir = rootDir.resolve("chapters");
        Path rtDir = rootDir.resolve("reward_tables");
        Files.createDirectories(chaptersDir);
        Files.createDirectories(rtDir);

        JsonObject bookJson = new JsonObject();
        bookJson.addProperty("schema_version", book.schemaVersion());
        bookJson.addProperty("title", book.title());
        bookJson.addProperty("default_quest_shape", book.defaultQuestShape());
        bookJson.addProperty("default_hide_dependency_lines", book.defaultHideDependencyLines());
        bookJson.addProperty("progression_mode", book.progressionMode());

        JsonArray groupsArr = new JsonArray();
        for (ChapterGroup g : book.chapterGroups()) {
            JsonObject go = new JsonObject();
            go.addProperty("id", g.id());
            go.addProperty("title", g.title());
            go.addProperty("order_index", g.orderIndex());
            groupsArr.add(go);
        }
        bookJson.add("chapter_groups", groupsArr);

        JsonArray chaptersArr = new JsonArray();
        for (ChapterDefinition ch : book.chapters()) {
            chaptersArr.add(ch.filename());
            Files.writeString(
                    chaptersDir.resolve(ch.filename() + ".json"),
                    GSON.toJson(serializeChapter(ch)) + "\n",
                    StandardCharsets.UTF_8
            );
        }
        bookJson.add("chapters", chaptersArr);

        JsonArray rtArr = new JsonArray();
        for (RewardTable rt : book.rewardTables().values()) {
            rtArr.add(rt.id());
            Files.writeString(
                    rtDir.resolve(rt.id() + ".json"),
                    GSON.toJson(serializeRewardTable(rt)) + "\n",
                    StandardCharsets.UTF_8
            );
        }
        bookJson.add("reward_tables", rtArr);

        Files.writeString(rootDir.resolve("book.json"), GSON.toJson(bookJson) + "\n", StandardCharsets.UTF_8);
    }

    public static ChapterDefinition parseChapter(JsonObject obj) {
        String id = getString(obj, "id", "");
        String filename = getString(obj, "filename", id);
        String group = getString(obj, "group", "");
        int orderIndex = getInt(obj, "order_index", 0);
        String title = getString(obj, "title", filename);
        List<String> subtitle = getStringList(obj, "subtitle");
        QuestIcon icon = obj.has("icon") && !obj.get("icon").isJsonNull()
                ? parseIcon(obj.get("icon")) : null;
        String defaultShape = getString(obj, "default_quest_shape", "circle");
        boolean defaultHideLines = getBool(obj, "default_hide_dependency_lines", false);
        String progressionMode = getString(obj, "progression_mode", "flexible");

        List<QuestDefinition> quests = new ArrayList<>();
        if (obj.has("quests") && obj.get("quests").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("quests")) {
                JsonObject quest = el.getAsJsonObject();
                if (defaultHideLines && !quest.has("hide_dependency_lines")) {
                    quest.addProperty("hide_dependency_lines", true);
                }
                quests.add(parseQuest(quest));
            }
        }

        List<QuestLink> links = new ArrayList<>();
        if (obj.has("quest_links") && obj.get("quest_links").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("quest_links")) {
                JsonObject lo = el.getAsJsonObject();
                links.add(new QuestLink(
                        getString(lo, "id", ""),
                        getString(lo, "linked_quest", ""),
                        getDouble(lo, "x", 0.0),
                        getDouble(lo, "y", 0.0),
                        getNullableString(lo, "shape"),
                        getDouble(lo, "size", 1.0)
                ));
            }
        }

        List<ChapterImage> images = new ArrayList<>();
        if (obj.has("images") && obj.get("images").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("images")) {
                JsonObject io = el.getAsJsonObject();
                images.add(new ChapterImage(
                        getString(io, "image", ""),
                        getDouble(io, "x", 0.0),
                        getDouble(io, "y", 0.0),
                        getDouble(io, "width", 1.0),
                        getDouble(io, "height", 1.0),
                        getDouble(io, "rotation", 0.0),
                        getStringList(io, "hover"),
                        getInt(io, "color", 0xFFFFFF),
                        getInt(io, "alpha", 255),
                        getInt(io, "order", 0),
                        getBool(io, "corner", false),
                        getString(io, "click", ""),
                        getNullableString(io, "dependency")
                ));
            }
        }

        return new ChapterDefinition(
                id, filename, group, orderIndex, title, subtitle, icon,
                defaultShape, defaultHideLines, progressionMode, quests, links, images,
                getBool(obj, "always_invisible", false),
                getNullableString(obj, "autofocus_id"),
                getBool(obj, "disable_toast", false)
        );
    }

    public static JsonObject serializeChapter(ChapterDefinition ch) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", ch.id());
        obj.addProperty("filename", ch.filename());
        obj.addProperty("group", ch.groupId());
        obj.addProperty("order_index", ch.orderIndex());
        obj.addProperty("title", ch.title());
        obj.add("subtitle", toStringArray(ch.subtitle()));
        if (ch.icon() != null) {
            obj.add("icon", serializeIcon(ch.icon()));
        }
        obj.addProperty("default_quest_shape", ch.defaultQuestShape());
        obj.addProperty("default_hide_dependency_lines", ch.defaultHideDependencyLines());
        obj.addProperty("progression_mode", ch.progressionMode());
        if (ch.alwaysInvisible()) obj.addProperty("always_invisible", true);
        if (ch.autofocusId() != null) obj.addProperty("autofocus_id", ch.autofocusId());
        if (ch.disableToast()) obj.addProperty("disable_toast", true);

        JsonArray questsArr = new JsonArray();
        for (QuestDefinition q : ch.quests()) {
            questsArr.add(serializeQuest(q));
        }
        obj.add("quests", questsArr);

        JsonArray linksArr = new JsonArray();
        for (QuestLink l : ch.questLinks()) {
            JsonObject lo = new JsonObject();
            lo.addProperty("id", l.id());
            lo.addProperty("linked_quest", l.linkedQuestId());
            lo.addProperty("x", l.x());
            lo.addProperty("y", l.y());
            if (l.shape() != null) lo.addProperty("shape", l.shape());
            if (l.size() != 1.0) lo.addProperty("size", l.size());
            linksArr.add(lo);
        }
        obj.add("quest_links", linksArr);

        if (!ch.images().isEmpty()) {
            JsonArray imgsArr = new JsonArray();
            for (ChapterImage im : ch.images()) {
                JsonObject io = new JsonObject();
                io.addProperty("image", im.image());
                io.addProperty("x", im.x());
                io.addProperty("y", im.y());
                io.addProperty("width", im.width());
                io.addProperty("height", im.height());
                io.addProperty("rotation", im.rotation());
                if (!im.hover().isEmpty()) {
                    io.add("hover", toStringArray(im.hover()));
                }
                if (im.color() != 0xFFFFFF) io.addProperty("color", im.color());
                if (im.alpha() != 255) io.addProperty("alpha", im.alpha());
                if (im.order() != 0) io.addProperty("order", im.order());
                if (im.alignToCorner()) io.addProperty("corner", true);
                if (!im.click().isEmpty()) io.addProperty("click", im.click());
                if (im.dependency() != null) io.addProperty("dependency", im.dependency());
                imgsArr.add(io);
            }
            obj.add("images", imgsArr);
        }

        return obj;
    }

    public static QuestDefinition parseQuest(JsonObject obj) {
        List<QuestTask> tasks = new ArrayList<>();
        if (obj.has("tasks") && obj.get("tasks").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("tasks")) {
                tasks.add(parseTask(el.getAsJsonObject()));
            }
        }
        List<QuestReward> rewards = new ArrayList<>();
        Map<String, RewardOptions> rewardOptions = new LinkedHashMap<>();
        if (obj.has("rewards") && obj.get("rewards").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("rewards")) {
                QuestReward reward = parseReward(el.getAsJsonObject());
                rewards.add(reward);
                RewardOptions options = parseRewardOptions(el.getAsJsonObject());
                if (!options.equals(RewardOptions.DEFAULT)) {
                    rewardOptions.put(reward.id(), options);
                }
            }
        }
        return new QuestDefinition(
                getString(obj, "id", ""),
                getDouble(obj, "x", 0.0),
                getDouble(obj, "y", 0.0),
                getDouble(obj, "size", 1.0),
                getNullableString(obj, "shape"),
                getNullableString(obj, "title"),
                getNullableString(obj, "subtitle"),
                getStringList(obj, "description"),
                obj.has("icon") && !obj.get("icon").isJsonNull() ? parseIcon(obj.get("icon")) : null,
                getDouble(obj, "icon_scale", 1.0),
                getStringList(obj, "dependencies"),
                getStringList(obj, "external_dependencies"),
                getInt(obj, "min_required_dependencies", 0),
                getBool(obj, "optional", false),
                getBool(obj, "invisible", false),
                getBool(obj, "hide_dependency_lines", false),
                getBool(obj, "hide_dependent_lines", false),
                getBool(obj, "hide_details_until_startable", false),
                getBool(obj, "hide_until_deps_visible", false),
                getBool(obj, "hide_lock_icon", false),
                getBool(obj, "disable_toast", false),
                getBool(obj, "can_repeat", false),
                getInt(obj, "min_width", 0),
                getNullableString(obj, "progression_mode"),
                tasks,
                rewards,
                QuestExtras.fromMap(toJavaMap(obj), Map.of(), rewardOptions)
        );
    }

    public static JsonObject serializeQuest(QuestDefinition q) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", q.id());
        obj.addProperty("x", q.x());
        obj.addProperty("y", q.y());
        obj.addProperty("size", q.size());
        if (q.shape() != null) obj.addProperty("shape", q.shape());
        if (q.title() != null) obj.addProperty("title", q.title());
        if (q.subtitle() != null) obj.addProperty("subtitle", q.subtitle());
        if (!q.description().isEmpty()) obj.add("description", toStringArray(q.description()));
        if (q.icon() != null) obj.add("icon", serializeIcon(q.icon()));
        if (q.iconScale() != 1.0) obj.addProperty("icon_scale", q.iconScale());
        if (!q.dependencies().isEmpty()) obj.add("dependencies", toStringArray(q.dependencies()));
        if (!q.externalDependencies().isEmpty()) obj.add("external_dependencies", toStringArray(q.externalDependencies()));
        if (q.minRequiredDependencies() > 0) obj.addProperty("min_required_dependencies", q.minRequiredDependencies());
        if (q.optional()) obj.addProperty("optional", true);
        if (q.invisible()) obj.addProperty("invisible", true);
        obj.addProperty("hide_dependency_lines", q.hideDependencyLines());
        if (q.hideDependentLines()) obj.addProperty("hide_dependent_lines", true);
        if (q.hideDetailsUntilStartable()) obj.addProperty("hide_details_until_startable", true);
        if (q.hideUntilDepsVisible()) obj.addProperty("hide_until_deps_visible", true);
        if (q.hideLockIcon()) obj.addProperty("hide_lock_icon", true);
        if (q.disableToast()) obj.addProperty("disable_toast", true);
        if (q.canRepeat()) obj.addProperty("can_repeat", true);
        if (q.minWidth() > 0) obj.addProperty("min_width", q.minWidth());
        if (q.progressionMode() != null) obj.addProperty("progression_mode", q.progressionMode());

        q.extras().toMap().forEach((key, value) -> obj.add(key, toJsonElement(value)));

        JsonArray tasksArr = new JsonArray();
        for (QuestTask t : q.tasks()) {
            tasksArr.add(serializeTask(t));
        }
        obj.add("tasks", tasksArr);

        if (!q.rewards().isEmpty()) {
            JsonArray rewArr = new JsonArray();
            for (QuestReward r : q.rewards()) {
                JsonObject ro = serializeReward(r);
                RewardOptions options = q.extras().rewardOptions(r.id());
                if (options.autoClaim() != RewardOptions.AutoClaim.DISABLED) {
                    ro.addProperty("auto", options.autoClaim().name().toLowerCase(java.util.Locale.ROOT));
                }
                if (options.icon() != null) ro.add("icon", serializeIcon(options.icon()));
                if (options.ignoreRewardBlocking()) ro.addProperty("ignore_reward_blocking", true);
                if (options.onlyOne()) ro.addProperty("only_one", true);
                rewArr.add(ro);
            }
            obj.add("rewards", rewArr);
        }
        return obj;
    }

    public static QuestTask parseTask(JsonObject obj) {
        String id = getString(obj, "id", "");
        String type = getString(obj, "type", "item");
        String title = getNullableString(obj, "title");
        QuestIcon icon = obj.has("icon") && !obj.get("icon").isJsonNull() ? parseIcon(obj.get("icon")) : null;
        boolean optional = getBool(obj, "optional_task", false);
        boolean disableToast = getBool(obj, "disable_toast", false);

        return switch (type) {
            case "item" -> {
                ItemMatcher matcher = obj.has("matcher") && obj.get("matcher").isJsonObject()
                        ? parseMatcher(obj.getAsJsonObject("matcher"))
                        : new ItemMatcher.ExactItem(getString(obj, "item", "minecraft:air"));
                long count = getLong(obj, "count", 1L);
                boolean consume = getBool(obj, "consume_items", false);
                yield new QuestTask.ItemTask(id, title, icon, optional, disableToast, matcher, count, consume,
                        getBool(obj, "only_from_crafting", false), getBool(obj, "task_screen_only", false));
            }
            case "fluid" -> new QuestTask.FluidTask(
                    id, title, icon, optional, disableToast,
                    getString(obj, "fluid", "minecraft:water"),
                    getLong(obj, "amount", 1000L)
            );
            case "checkmark" -> new QuestTask.CheckmarkTask(id, title, icon, optional, disableToast);
            case "advancement" -> new QuestTask.AdvancementTask(
                    id, title, icon, optional, disableToast,
                    getString(obj, "advancement", ""),
                    getNullableString(obj, "criterion")
            );
            case "dimension" -> new QuestTask.DimensionTask(
                    id, title, icon, optional, disableToast,
                    getString(obj, "dimension", "minecraft:overworld")
            );
            case "custom" -> new QuestTask.CustomTask(
                    id, title, icon, optional, disableToast,
                    getString(obj, "custom_key", title != null ? title : id),
                    getLong(obj, "max_progress", 1L)
            );
            default -> QuestTask.WorldTask.fromMap(id, title, icon, optional, disableToast, toJavaMap(obj));
        };
    }

    public static JsonObject serializeTask(QuestTask t) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", t.id());
        obj.addProperty("type", t.type());
        if (t.title() != null) obj.addProperty("title", t.title());
        if (t.icon() != null) obj.add("icon", serializeIcon(t.icon()));
        if (t.optionalTask()) obj.addProperty("optional_task", true);
        if (t.disableToast()) obj.addProperty("disable_toast", true);

        switch (t) {
            case QuestTask.ItemTask it -> {
                obj.add("matcher", serializeMatcher(it.matcher()));
                obj.addProperty("count", it.count());
                if (it.consumeItems()) obj.addProperty("consume_items", true);
                if (it.onlyFromCrafting()) obj.addProperty("only_from_crafting", true);
                if (it.taskScreenOnly()) obj.addProperty("task_screen_only", true);
            }
            case QuestTask.FluidTask ft -> {
                obj.addProperty("fluid", ft.fluidId());
                obj.addProperty("amount", ft.amount());
            }
            case QuestTask.CheckmarkTask ignored -> {
            }
            case QuestTask.AdvancementTask at -> {
                obj.addProperty("advancement", at.advancementId());
                if (at.criterion() != null && !at.criterion().isEmpty()) {
                    obj.addProperty("criterion", at.criterion());
                }
            }
            case QuestTask.DimensionTask dt -> obj.addProperty("dimension", dt.dimensionId());
            case QuestTask.CustomTask ct -> {
                obj.addProperty("custom_key", ct.customKey());
                obj.addProperty("max_progress", ct.maxProgress());
            }
            case QuestTask.WorldTask wt -> addMissing(obj, wt.data());
        }
        return obj;
    }

    public static QuestReward parseReward(JsonObject obj) {
        String id = getString(obj, "id", "");
        String type = getString(obj, "type", "item");
        String title = getNullableString(obj, "title");
        boolean exclude = getBool(obj, "exclude_from_claim_all", false);
        boolean teamReward = getBool(obj, "team_reward", false);

        return switch (type) {
            case "item" -> new QuestReward.ItemReward(
                    id, title, exclude, teamReward,
                    getString(obj, "item", "minecraft:air"),
                    getObjectMap(obj, "components"),
                    getInt(obj, "count", 1),
                    getInt(obj, "random_bonus", 0)
            );
            case "xp", "xp_levels" -> new QuestReward.XpReward(
                    id, title, exclude, teamReward,
                    getInt(obj, "xp", 0),
                    getInt(obj, "xp_levels", 0)
            );
            case "loot" -> new QuestReward.LootReward(
                    id, title, exclude, teamReward,
                    getString(obj, "table_id", "")
            );
            case "random" -> new QuestReward.RandomReward(
                    id, title, exclude, teamReward,
                    getString(obj, "table_id", "")
            );
            case "choice" -> new QuestReward.ChoiceReward(
                    id, title, exclude, teamReward,
                    getString(obj, "table_id", "")
            );
            case "all_table" -> new QuestReward.AllTableReward(
                    id, title, exclude, teamReward,
                    getString(obj, "table_id", "")
            );
            default -> new QuestReward.ActionReward(id, title, exclude, teamReward, type, toJavaMap(obj));
        };
    }

    public static JsonObject serializeReward(QuestReward r) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", r.id());
        obj.addProperty("type", r.type());
        if (r.title() != null) obj.addProperty("title", r.title());
        if (r.excludeFromClaimAll()) obj.addProperty("exclude_from_claim_all", true);
        if (r.teamReward()) obj.addProperty("team_reward", true);

        switch (r) {
            case QuestReward.ItemReward ir -> {
                obj.addProperty("item", ir.itemId());
                if (!ir.components().isEmpty()) {
                    obj.add("components", toJsonElement(ir.components()));
                }
                obj.addProperty("count", ir.count());
                if (ir.randomBonus() > 0) obj.addProperty("random_bonus", ir.randomBonus());
            }
            case QuestReward.XpReward xr -> {
                obj.addProperty("xp", xr.xp());
                if (xr.xpLevels() > 0) obj.addProperty("xp_levels", xr.xpLevels());
            }
            case QuestReward.LootReward lr -> obj.addProperty("table_id", lr.tableId());
            case QuestReward.RandomReward rr -> obj.addProperty("table_id", rr.tableId());
            case QuestReward.ChoiceReward cr -> obj.addProperty("table_id", cr.tableId());
            case QuestReward.AllTableReward ar -> obj.addProperty("table_id", ar.tableId());
            case QuestReward.ActionReward ar -> addMissing(obj, ar.data());
        }
        return obj;
    }

    private static RewardOptions parseRewardOptions(JsonObject obj) {
        RewardOptions.AutoClaim auto = RewardOptions.AutoClaim.byName(getString(obj, "auto", ""));
        return new RewardOptions(
                auto == null ? RewardOptions.AutoClaim.DISABLED : auto,
                obj.has("icon") && !obj.get("icon").isJsonNull() ? parseIcon(obj.get("icon")) : null,
                getBool(obj, "ignore_reward_blocking", false),
                getBool(obj, "only_one", false)
        );
    }

    private static void addMissing(JsonObject obj, Map<String, Object> data) {
        data.forEach((key, value) -> {
            if (!obj.has(key)) {
                obj.add(key, toJsonElement(value));
            }
        });
    }

    public static RewardTable parseRewardTable(JsonObject obj) {
        List<RewardTable.Entry> entries = new ArrayList<>();
        if (obj.has("entries") && obj.get("entries").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("entries")) {
                JsonObject eo = el.getAsJsonObject();
                entries.add(new RewardTable.Entry(
                        getDouble(eo, "weight", 1.0),
                        getString(eo, "item", "minecraft:air"),
                        getInt(eo, "count", 1),
                        getInt(eo, "random_bonus", 0),
                        getObjectMap(eo, "components"),
                        eo.has("reward") ? parseReward(eo.getAsJsonObject("reward")) : null
                ));
            }
        }
        return new RewardTable(
                getString(obj, "id", ""),
                getString(obj, "filename", ""),
                getString(obj, "title", ""),
                getInt(obj, "loot_size", 1),
                getBool(obj, "hide_tooltip", false),
                getBool(obj, "use_title", false),
                entries,
                getBool(obj, "placeholder", false),
                getDouble(obj, "empty_weight", 0.0),
                obj.has("icon") && !obj.get("icon").isJsonNull() ? parseIcon(obj.get("icon")) : null
        );
    }

    public static JsonObject serializeRewardTable(RewardTable rt) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", rt.id());
        obj.addProperty("filename", rt.filename());
        obj.addProperty("title", rt.title());
        obj.addProperty("loot_size", rt.lootSize());
        obj.addProperty("hide_tooltip", rt.hideTooltip());
        obj.addProperty("use_title", rt.useTitle());
        if (rt.placeholder()) obj.addProperty("placeholder", true);
        if (rt.emptyWeight() > 0.0) obj.addProperty("empty_weight", rt.emptyWeight());
        if (rt.icon() != null) obj.add("icon", serializeIcon(rt.icon()));
        JsonArray entriesArr = new JsonArray();
        for (RewardTable.Entry e : rt.entries()) {
            JsonObject eo = new JsonObject();
            eo.addProperty("weight", e.weight());
            eo.addProperty("item", e.itemId());
            eo.addProperty("count", e.count());
            if (e.randomBonus() > 0) eo.addProperty("random_bonus", e.randomBonus());
            if (!e.components().isEmpty()) eo.add("components", toJsonElement(e.components()));
            if (e.reward() != null) eo.add("reward", serializeReward(e.reward()));
            entriesArr.add(eo);
        }
        obj.add("entries", entriesArr);
        return obj;
    }

    public static QuestIcon parseIcon(JsonElement el) {
        if (el.isJsonPrimitive()) {
            return new QuestIcon.ItemIcon(el.getAsString());
        }
        JsonObject obj = el.getAsJsonObject();
        String type = getString(obj, "type", "item");
        if ("texture".equals(type)) {
            return new QuestIcon.TextureIcon(getString(obj, "texture", ""));
        }
        return new QuestIcon.ItemIcon(
                getString(obj, "item", "minecraft:air"),
                getObjectMap(obj, "components"),
                getObjectMap(obj, "forge_caps")
        );
    }

    public static JsonObject serializeIcon(QuestIcon icon) {
        JsonObject obj = new JsonObject();
        obj.addProperty("type", icon.type());
        switch (icon) {
            case QuestIcon.ItemIcon ii -> {
                obj.addProperty("item", ii.itemId());
                if (!ii.components().isEmpty()) obj.add("components", toJsonElement(ii.components()));
                if (!ii.forgeCaps().isEmpty()) obj.add("forge_caps", toJsonElement(ii.forgeCaps()));
            }
            case QuestIcon.TextureIcon ti -> obj.addProperty("texture", ti.textureId());
        }
        return obj;
    }

    public static ItemMatcher parseMatcher(JsonObject obj) {
        String kind = getString(obj, "kind", "item");
        return switch (kind) {
            case "tag" -> new ItemMatcher.TagMatcher(getString(obj, "tag", ""));
            case "id_regex" -> new ItemMatcher.IdRegexMatcher(getString(obj, "pattern", ".*"));
            case "or" -> new ItemMatcher.OrMatcher(parseMatcherList(obj));
            case "and" -> new ItemMatcher.AndMatcher(parseMatcherList(obj));
            case "mod" -> new ItemMatcher.ModMatcher(getString(obj, "mod_id", ""));
            case "not" -> new ItemMatcher.NotMatcher(parseMatcherList(obj));
            case "only_one" -> new ItemMatcher.OneOfMatcher(parseMatcherList(obj));
            case "block" -> new ItemMatcher.BlockMatcher();
            case "data" -> new ItemMatcher.DataMatcher(
                    getObjectMap(obj, "components"), obj.has("strict") && obj.get("strict").getAsBoolean());
            case "unknown" -> new ItemMatcher.UnknownMatcher(getString(obj, "description", ""));
            default -> new ItemMatcher.ExactItem(
                    getString(obj, "item", "minecraft:air"),
                    getObjectMap(obj, "components"),
                    getObjectMap(obj, "forge_caps"),
                    parseDataMatch(getString(obj, "match", "auto"))
            );
        };
    }

    public static JsonObject serializeMatcher(ItemMatcher matcher) {
        JsonObject obj = new JsonObject();
        obj.addProperty("kind", matcher.kind());
        switch (matcher) {
            case ItemMatcher.ExactItem ei -> {
                obj.addProperty("item", ei.itemId());
                if (!ei.components().isEmpty()) obj.add("components", toJsonElement(ei.components()));
                if (!ei.forgeCaps().isEmpty()) obj.add("forge_caps", toJsonElement(ei.forgeCaps()));
                if (ei.dataMatch() != ItemMatcher.DataMatch.AUTO) {
                    obj.addProperty("match", ei.dataMatch().name().toLowerCase(java.util.Locale.ROOT));
                }
            }
            case ItemMatcher.TagMatcher tm -> obj.addProperty("tag", tm.tag());
            case ItemMatcher.IdRegexMatcher rm -> obj.addProperty("pattern", rm.pattern());
            case ItemMatcher.OrMatcher om -> obj.add("matchers", serializeMatcherList(om.matchers()));
            case ItemMatcher.AndMatcher am -> obj.add("matchers", serializeMatcherList(am.matchers()));
            case ItemMatcher.ModMatcher mm -> obj.addProperty("mod_id", mm.modId());
            case ItemMatcher.NotMatcher nm -> obj.add("matchers", serializeMatcherList(nm.matchers()));
            case ItemMatcher.OneOfMatcher om -> obj.add("matchers", serializeMatcherList(om.matchers()));
            case ItemMatcher.BlockMatcher ignored -> {
            }
            case ItemMatcher.DataMatcher dm -> {
                obj.add("components", toJsonElement(dm.components()));
                obj.addProperty("strict", dm.strict());
            }
            case ItemMatcher.UnknownMatcher um -> obj.addProperty("description", um.description());
        }
        return obj;
    }

    private static ItemMatcher.DataMatch parseDataMatch(String name) {
        for (ItemMatcher.DataMatch mode : ItemMatcher.DataMatch.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return ItemMatcher.DataMatch.AUTO;
    }

    private static List<ItemMatcher> parseMatcherList(JsonObject obj) {
        List<ItemMatcher> list = new ArrayList<>();
        if (obj.has("matchers") && obj.get("matchers").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("matchers")) {
                list.add(parseMatcher(el.getAsJsonObject()));
            }
        }
        return list;
    }

    private static JsonArray serializeMatcherList(List<ItemMatcher> list) {
        JsonArray arr = new JsonArray();
        for (ItemMatcher m : list) {
            arr.add(serializeMatcher(m));
        }
        return arr;
    }

    private static String getString(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }

    @Nullable
    private static String getNullableString(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : null;
    }

    private static int getInt(JsonObject obj, String key, int def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : def;
    }

    private static long getLong(JsonObject obj, String key, long def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsLong() : def;
    }

    private static double getDouble(JsonObject obj, String key, double def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsDouble() : def;
    }

    private static boolean getBool(JsonObject obj, String key, boolean def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsBoolean() : def;
    }

    private static List<String> getStringList(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonElement el : obj.getAsJsonArray(key)) {
            if (!el.isJsonNull()) {
                out.add(el.getAsString());
            }
        }
        return out;
    }

    private static JsonArray toStringArray(List<String> list) {
        JsonArray arr = new JsonArray();
        for (String s : list) {
            arr.add(s);
        }
        return arr;
    }

    private static Map<String, Object> getObjectMap(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonObject()) {
            return Map.of();
        }
        return toJavaMap(obj.getAsJsonObject(key));
    }

    private static Map<String, Object> toJavaMap(JsonObject obj) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            map.put(e.getKey(), toJavaObject(e.getValue()));
        }
        return map;
    }

    private static Object toJavaObject(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonObject()) {
            return toJavaMap(el.getAsJsonObject());
        }
        if (el.isJsonArray()) {
            List<Object> list = new ArrayList<>();
            for (JsonElement item : el.getAsJsonArray()) {
                list.add(toJavaObject(item));
            }
            return list;
        }
        JsonPrimitive prim = el.getAsJsonPrimitive();
        if (prim.isBoolean()) return prim.getAsBoolean();
        if (prim.isNumber()) {
            String raw = prim.getAsString();
            if (raw.contains(".") || raw.contains("e") || raw.contains("E")) {
                return prim.getAsDouble();
            }
            return prim.getAsLong();
        }
        return prim.getAsString();
    }

    private static JsonElement toJsonElement(Object val) {
        return GSON.toJsonTree(val);
    }
}
