package com.ashfall.quests.client;

import com.ashfall.quests.model.ItemMatcher;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.QuestTask.WorldTask;
import com.ashfall.quests.model.RawData;
import com.ashfall.quests.model.RewardTable;
import com.ashfall.quests.neoforge.GameItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Names and icons of quests, tasks and rewards, including those that the quest book leaves out.
 */
final class QuestLabels {

    /** How long one of several icons is shown before the next. */
    private static final long CYCLE_MS = 1000L;

    private static final Map<String, List<Picture>> PICTURES = new HashMap<>();
    private static final Map<String, Component> NAMES = new HashMap<>();

    private QuestLabels() {
    }

    /** To be called when the book, the language or the textures may have changed. */
    static void forget() {
        PICTURES.clear();
        NAMES.clear();
        Picture.OfSprite.forget();
    }

    /** Like computeIfAbsent, but the value may be built from other values of the same map. */
    private static <T> T remember(Map<String, T> map, String id, Function<String, T> make) {
        T value = map.get(id);
        if (value == null) {
            value = make.apply(id);
            map.put(id, value);
        }
        return value;
    }

    /** The picture that is its turn now. */
    static Picture current(List<Picture> pictures) {
        return pictures.get((int) (Util.getMillis() / CYCLE_MS % pictures.size()));
    }

    private static String key(String name) {
        return "gui.ashfall_quests." + name;
    }

    // ------------------------------------------------------------------ quests

    static Component title(QuestDefinition quest) {
        return remember(NAMES, quest.id(), id -> {
            if (quest.title() != null) {
                return QuestText.format(quest.title());
            }
            return quest.tasks().isEmpty() ? Component.translatable(key("unnamed")) : title(quest.tasks().getFirst());
        });
    }

    static List<Picture> pictures(QuestDefinition quest) {
        return remember(PICTURES, quest.id(), id -> {
            Picture own = Picture.of(quest.icon());
            if (own != null) {
                return List.of(own);
            }
            List<Picture> out = new ArrayList<>();
            quest.tasks().forEach(task -> out.addAll(pictures(task)));
            return out.isEmpty() ? List.of(Picture.of(Items.BOOK)) : out;
        });
    }

    // ------------------------------------------------------------------- tasks

    static Component title(QuestTask task) {
        return remember(NAMES, task.id(), id -> task.title() != null
                ? QuestText.format(task.title()) : defaultTitle(task));
    }

    private static Component defaultTitle(QuestTask task) {
        return switch (task) {
            case QuestTask.ItemTask item -> counted(item.maxProgress(), itemName(item.matcher()));
            case QuestTask.FluidTask fluid -> Component.literal(String.format("%,d mB ", fluid.amount()))
                    .append(Picture.OfFluid.byId(fluid.fluidId()) instanceof Picture.OfFluid found
                            ? found.fluid().getDescription() : Component.literal(fluid.fluidId()));
            case QuestTask.CheckmarkTask ignored -> Component.translatable(key("task.checkmark"));
            case QuestTask.AdvancementTask advancement ->
                    Component.translatable(key("task.advancement"), readable(advancement.advancementId()));
            case QuestTask.DimensionTask dimension ->
                    Component.translatable(key("task.dimension"), readable(dimension.dimensionId()));
            case QuestTask.CustomTask ignored -> Component.translatable(key("task.custom"));
            case WorldTask world -> worldTitle(world);
        };
    }

    private static Component worldTitle(WorldTask task) {
        Component target = Component.literal(readable(task.target()));
        Identifier id = Identifier.tryParse(task.target());
        return switch (task.kind()) {
            case ENERGY -> Component.literal(String.format("%,d FE", task.value()));
            case XP -> Component.translatable(
                    key(task.target().equals("points") ? "task.xp" : "task.xp_levels"), task.value());
            case KILL -> Component.translatable(key("task.kill"), task.value(),
                    id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id)
                            ? BuiltInRegistries.ENTITY_TYPE.getValue(id).getDescription() : target);
            case STAT -> Component.translatable("stat." + task.target().replace(':', '.'))
                    .append(Component.literal(": " + String.format("%,d", task.value())));
            case BIOME -> Component.translatable(key("task.biome"), id == null ? target
                    : Component.translatable("biome." + id.getNamespace() + "." + id.getPath()));
            case STRUCTURE -> Component.translatable(key("task.structure"), target);
            case LOCATION -> Component.translatable(key("task.location"), target);
            case OBSERVATION -> Component.translatable(key("task.observation"), observed(id, target));
            case STAGE -> Component.translatable(key("task.stage"), target);
            case UNKNOWN -> Component.translatable(key("task.unknown"), task.type());
        };
    }

    private static Component observed(Identifier id, Component fallback) {
        if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
            return BuiltInRegistries.BLOCK.getValue(id).getName();
        }
        return id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id)
                ? BuiltInRegistries.ENTITY_TYPE.getValue(id).getDescription() : fallback;
    }

    private static MutableComponent counted(long count, Component name) {
        return count > 1 ? Component.literal(String.format("%,dx ", count)).append(name) : name.copy();
    }

    private static Component itemName(ItemMatcher matcher) {
        if (matcher instanceof ItemMatcher.ExactItem item) {
            ItemStack stack = GameItems.stack(item.itemId(), item.components(), 1, Picture.registries());
            return stack.isEmpty() ? Component.literal(item.itemId()) : stack.getHoverName();
        }
        if (matcher instanceof ItemMatcher.TagMatcher tag) {
            return Component.translatable(key("task.any_of"), "#" + tag.tag());
        }
        List<ItemStack> examples = GameItems.examples(matcher, Picture.registries());
        return examples.size() == 1 ? examples.getFirst().getHoverName()
                : examples.isEmpty() ? Component.translatable(key("task.any_of"), "?")
                : Component.translatable(key("task.any_of"), examples.getFirst().getHoverName().copy().append(", ..."));
    }

    /** {@code minecraft:the_nether} as "The Nether". */
    static String readable(String id) {
        String path = id.substring(Math.max(id.lastIndexOf(':'), id.lastIndexOf('/')) + 1);
        StringBuilder out = new StringBuilder();
        for (String word : path.split("_")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0)))
                        .append(word.substring(1));
            }
        }
        return out.toString();
    }

    static List<Picture> pictures(QuestTask task) {
        return remember(PICTURES, task.id(), id -> {
            Picture own = Picture.of(task.icon());
            return own != null ? List.of(own) : defaultPictures(task);
        });
    }

    private static List<Picture> defaultPictures(QuestTask task) {
        return switch (task) {
            case QuestTask.ItemTask item -> {
                List<Picture> out = new ArrayList<>();
                GameItems.examples(item.matcher(), Picture.registries())
                        .forEach(stack -> out.add(new Picture.OfItem(stack)));
                String id = item.matcher().primaryItemId();
                yield out.isEmpty()
                        ? List.of(new Picture.OfItem(GameItems.missing(id == null ? describe(item.matcher()) : id)))
                        : out;
            }
            case QuestTask.FluidTask fluid -> List.of(Picture.OfFluid.byId(fluid.fluidId()));
            case QuestTask.CheckmarkTask ignored -> List.of(Picture.own("checkbox"));
            case QuestTask.AdvancementTask ignored -> List.of(Picture.of(Items.KNOWLEDGE_BOOK));
            case QuestTask.DimensionTask dimension -> List.of(Picture.of(switch (dimension.dimensionId()) {
                case "minecraft:the_nether" -> Items.NETHERRACK;
                case "minecraft:the_end" -> Items.END_STONE;
                case "minecraft:overworld" -> Items.GRASS_BLOCK;
                default -> Items.ENDER_EYE;
            }));
            case QuestTask.CustomTask ignored -> List.of(Picture.of(Items.PAPER));
            case WorldTask world -> List.of(switch (world.kind()) {
                case ENERGY -> Picture.of(Items.REDSTONE);
                case XP -> Picture.of(Items.EXPERIENCE_BOTTLE);
                case KILL -> itemOr(world.target() + "_spawn_egg", Items.IRON_SWORD);
                case STAT -> Picture.of(Items.WRITABLE_BOOK);
                case BIOME -> Picture.of(Items.OAK_SAPLING);
                case STRUCTURE -> Picture.of(Items.MAP);
                case LOCATION -> Picture.of(Items.COMPASS);
                case OBSERVATION -> itemOr(world.target(), Items.SPYGLASS);
                case STAGE -> Picture.of(Items.NAME_TAG);
                case UNKNOWN -> Picture.of(Items.PAPER);
            });
        };
    }

    private static String describe(ItemMatcher matcher) {
        return matcher instanceof ItemMatcher.TagMatcher tag ? "#" + tag.tag() : matcher.kind();
    }

    private static Picture itemOr(String id, Item fallback) {
        ItemStack stack = GameItems.stack(id, Map.of(), 1, Picture.registries());
        return stack.isEmpty() ? Picture.of(fallback) : new Picture.OfItem(stack);
    }

    // ----------------------------------------------------------------- rewards

    static Component title(QuestReward reward) {
        return remember(NAMES, reward.id(), id -> reward.title() != null
                ? QuestText.format(reward.title()) : defaultTitle(reward));
    }

    private static Component defaultTitle(QuestReward reward) {
        return switch (reward) {
            case QuestReward.ItemReward item -> itemReward(item);
            case QuestReward.XpReward xp -> xp.xpLevels() > 0
                    ? Component.translatable(key("reward.xp_levels"), xp.xpLevels())
                    : Component.translatable(key("reward.xp"), xp.xp());
            case QuestReward.LootReward loot -> tableTitle(loot.tableId(), "reward.random");
            case QuestReward.RandomReward random -> tableTitle(random.tableId(), "reward.random");
            case QuestReward.ChoiceReward choice -> tableTitle(choice.tableId(), "reward.choice");
            case QuestReward.AllTableReward all -> tableTitle(all.tableId(), "reward.all_table");
            case QuestReward.ActionReward action -> switch (action.type()) {
                case "command" -> Component.translatable(key("reward.command"));
                case "gamestage" -> Component.translatable(key("reward.stage"),
                        readable(RawData.string(action.data(), "stage", "")));
                case "advancement" -> Component.translatable(key("reward.advancement"),
                        readable(RawData.string(action.data(), "advancement", "")));
                case "toast" -> QuestText.format(RawData.string(action.data(), "description", ""));
                default -> Component.translatable(key("reward.unknown"), action.type());
            };
        };
    }

    private static Component itemReward(QuestReward.ItemReward item) {
        ItemStack stack = GameItems.stack(item.itemId(), item.components(), 1, Picture.registries());
        Component name = stack.isEmpty() ? Component.literal(item.itemId()) : stack.getHoverName();
        return item.randomBonus() == 0 ? counted(item.count(), name)
                : Component.literal(item.count() + "-" + (item.count() + item.randomBonus()) + "x ").append(name);
    }

    private static Component tableTitle(String tableId, String fallback) {
        RewardTable table = AshfallQuestsClientState.book().rewardTable(tableId);
        return table != null && table.useTitle() ? QuestText.format(table.title())
                : Component.translatable(key(fallback));
    }

    static List<Picture> pictures(QuestReward reward) {
        return remember(PICTURES, reward.id(), id -> {
            Picture own = Picture.of(AshfallQuestsClientState.book().rewardOptions(id).icon());
            return own != null ? List.of(own) : defaultPictures(reward);
        });
    }

    private static List<Picture> defaultPictures(QuestReward reward) {
        return switch (reward) {
            case QuestReward.ItemReward item -> List.of(itemPicture(item.itemId(), item.components()));
            case QuestReward.XpReward ignored -> List.of(Picture.of(Items.EXPERIENCE_BOTTLE));
            case QuestReward.LootReward loot -> tablePictures(loot.tableId());
            case QuestReward.RandomReward random -> tablePictures(random.tableId());
            case QuestReward.ChoiceReward choice -> tablePictures(choice.tableId());
            case QuestReward.AllTableReward all -> tablePictures(all.tableId());
            case QuestReward.ActionReward action -> List.of(Picture.of(switch (action.type()) {
                case "command" -> Items.COMMAND_BLOCK;
                case "gamestage" -> Items.NAME_TAG;
                case "advancement" -> Items.KNOWLEDGE_BOOK;
                default -> Items.PAPER;
            }));
        };
    }

    private static Picture itemPicture(String itemId, Map<String, Object> components) {
        ItemStack stack = GameItems.stack(itemId, components, 1, Picture.registries());
        return new Picture.OfItem(stack.isEmpty() ? GameItems.missing(itemId) : stack);
    }

    private static List<Picture> tablePictures(String tableId) {
        QuestBook book = AshfallQuestsClientState.book();
        RewardTable table = book.rewardTable(tableId);
        if (table == null) {
            return List.of(Picture.of(Items.BARRIER));
        }
        Picture own = Picture.of(table.icon());
        if (own != null) {
            return List.of(own);
        }
        List<Picture> out = new ArrayList<>();
        table.entries().forEach(entry -> out.add(picture(entry)));
        return out.isEmpty() || table.hideTooltip() ? List.of(Picture.of(Items.CHEST)) : out;
    }

    static Picture picture(RewardTable.Entry entry) {
        // Rewards in tables are not cached: older files have no ids for them.
        if (entry.reward() == null || entry.reward() instanceof QuestReward.ItemReward) {
            return itemPicture(entry.itemId(), entry.components());
        }
        boolean table = entry.reward() instanceof QuestReward.LootReward
                || entry.reward() instanceof QuestReward.RandomReward
                || entry.reward() instanceof QuestReward.ChoiceReward
                || entry.reward() instanceof QuestReward.AllTableReward;
        // Two tables can contain each other.
        return table ? Picture.of(Items.CHEST) : defaultPictures(entry.reward()).getFirst();
    }

    static Component title(RewardTable.Entry entry) {
        if (entry.reward() != null) {
            return entry.reward().title() != null
                    ? QuestText.format(entry.reward().title()) : defaultTitle(entry.reward());
        }
        return itemReward(new QuestReward.ItemReward("", null, false, false,
                entry.itemId(), entry.components(), entry.count(), entry.randomBonus()));
    }
}
