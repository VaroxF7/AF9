package com.ashfall.quests.client;

import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.QuestTask.WorldTask;
import com.ashfall.quests.model.RewardOptions.AutoClaim;
import com.ashfall.quests.model.RewardTable;
import com.ashfall.quests.neoforge.GameItems;
import com.ashfall.quests.network.ClaimRewardPayload;
import com.ashfall.quests.network.SubmitTaskPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.joml.Matrix3x2f;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The window of one quest: tasks on the left, rewards on the right, and the description below.
 */
final class QuestPopup {

    private static final int PAD = 6;
    private static final int HEADER = 20;
    private static final int CELL = 22;
    private static final int LINE = 10;
    private static final int MIN_WIDTH = 220;

    /** One line of text or one picture of the description, with its place below the top of the description. */
    private record Placed(@Nullable FormattedCharSequence text, @Nullable QuestText.Block.Picture picture,
                          int x, int y, int width, int height) {
    }

    private record Button(int x, int y, int width, int height, Runnable onClick) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    private final QuestBookScreen screen;
    private final Font font;
    private final QuestDefinition quest;
    private final List<List<QuestText.Block>> pages;
    private int page;
    private int scroll;
    private int maxScroll;

    private List<Placed> layout = List.of();
    private int layoutWidth = -1;
    private int layoutPage = -1;
    private int layoutHeight;

    private final List<Button> buttons = new ArrayList<>();
    private ItemStack hoveredItem = ItemStack.EMPTY;
    @Nullable
    private Style hoveredStyle;
    private int x;
    private int y;
    private int width;
    private int height;

    QuestPopup(QuestBookScreen screen, Font font, QuestDefinition quest) {
        this.screen = screen;
        this.font = font;
        this.quest = quest;
        boolean hidden = quest.extras().hideTextUntilComplete()
                && !AshfallQuestsClientState.progress().isQuestCompleted(quest.id());
        this.pages = hidden
                ? List.of(List.of(new QuestText.Block.Text(
                Component.translatable("gui.ashfall_quests.text_hidden").withStyle(ChatFormatting.DARK_GRAY))))
                : QuestText.pages(quest.description());
    }

    QuestDefinition quest() {
        return quest;
    }

    ItemStack hoveredItem() {
        return hoveredItem;
    }

    // ----------------------------------------------------------------- drawing

    void draw(GuiGraphicsExtractor gui, int screenWidth, int screenHeight, int mouseX, int mouseY) {
        buttons.clear();
        hoveredItem = ItemStack.EMPTY;
        hoveredStyle = null;

        width = Math.clamp(Math.max(quest.minWidth(), screenWidth * 2 / 5), MIN_WIDTH,
                Math.max(MIN_WIDTH, screenWidth - 30));
        x = (screenWidth - width) / 2;
        List<QuestReward> rewards = quest.rewards().stream()
                .filter(r -> quest.extras().rewardOptions(r.id()).autoClaim() != AutoClaim.INVISIBLE).toList();
        int columns = Math.max(1, (width / 2 - 2 * PAD) / CELL);
        int rows = Math.max(1, Math.max(Math.ceilDiv(quest.tasks().size(), columns),
                Math.ceilDiv(rewards.size(), columns)));
        int listHeight = 14 + rows * CELL + 2;
        List<FormattedCharSequence> subtitle = quest.subtitle() == null ? List.of()
                : font.split(QuestText.format(quest.subtitle()).withStyle(s -> s.withItalic(true)), width - 2 * PAD);
        List<Component> notes = notes();
        layOutDescription(width - 2 * PAD - 4);

        int fixed = HEADER + listHeight + subtitle.size() * LINE + (subtitle.isEmpty() ? 0 : 4) + notes.size() * LINE + 2 * PAD
                + (pages.size() > 1 ? 16 : 0);
        height = Math.min(screenHeight - 16, fixed + layoutHeight);
        y = (screenHeight - height) / 2;

        gui.fill(0, 0, screenWidth, screenHeight, 0x80000000);
        gui.fill(x, y, x + width, y + height, 0xFA1B202C);
        gui.outline(x, y, width, height, 0xFF59637A);
        drawHeader(gui, mouseX, mouseY);

        int top = y + HEADER;
        int middle = x + width / 2;
        gui.horizontalLine(x + 1, x + width - 2, top, 0xFF3A4357);
        gui.verticalLine(middle, top, top + listHeight, 0xFF3A4357);
        gui.centeredText(font, Component.translatable("gui.ashfall_quests.tasks"), x + width / 4, top + 4, 0xFF9FB4D6);
        gui.centeredText(font, Component.translatable("gui.ashfall_quests.rewards"),
                middle + width / 4, top + 4, 0xFF9FB4D6);
        drawCells(gui, quest.tasks(), x, top + 14, columns, mouseX, mouseY, this::drawTask);
        if (rewards.isEmpty()) {
            gui.centeredText(font, Component.translatable("gui.ashfall_quests.no_rewards"),
                    middle + width / 4, top + 20, 0xFF6E778A);
        }
        drawCells(gui, rewards, middle, top + 14, columns, mouseX, mouseY, this::drawReward);
        gui.horizontalLine(x + 1, x + width - 2, top + listHeight, 0xFF3A4357);

        int textY = top + listHeight + PAD;
        for (Component note : notes) {
            gui.text(font, QuestBookScreen.fit(font, note, width - 2 * PAD), x + PAD, textY, 0xFFE0A84A, false);
            textY += LINE;
        }
        for (FormattedCharSequence line : subtitle) {
            gui.centeredText(font, line, x + width / 2, textY, 0xFFAAB4C4);
            textY += LINE;
        }
        textY += subtitle.isEmpty() ? 0 : 4;
        int bottom = y + height - PAD - (pages.size() > 1 ? 16 : 0);
        drawDescription(gui, textY, bottom, mouseX, mouseY);
        if (pages.size() > 1) {
            drawPageButtons(gui, mouseX, mouseY);
        }
    }

    private void drawHeader(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        int iconSize = 16;
        List<QuestDefinition> before = before();
        List<QuestDefinition> after = after();
        int left = x + 4;
        if (!before.isEmpty()) {
            smallButton(gui, left, "<", "gui.ashfall_quests.dependencies", mouseX, mouseY,
                    () -> openOneOf("gui.ashfall_quests.dependencies", before));
        }
        left += 15;
        if (!after.isEmpty()) {
            smallButton(gui, left, ">", "gui.ashfall_quests.dependents", mouseX, mouseY,
                    () -> openOneOf("gui.ashfall_quests.dependents", after));
        }
        int right = x + width - 17;
        smallButton(gui, right, "x", null, mouseX, mouseY, screen::closePopup);
        boolean pinned = AshfallQuestsClientState.isPinned(quest.id());
        smallButton(gui, right - 15, pinned ? "-" : "+",
                pinned ? "gui.ashfall_quests.unpin" : "gui.ashfall_quests.pin", mouseX, mouseY,
                () -> AshfallQuestsClientState.togglePin(quest.id()));

        Component title = QuestLabels.title(quest);
        int room = width - 2 * 36 - iconSize - 6;
        int textWidth = Math.min(room, font.width(title));
        int start = x + (width - textWidth - iconSize - 4) / 2;
        QuestLabels.current(QuestLabels.pictures(quest)).draw(gui, start, y + 2, iconSize);
        gui.text(font, QuestBookScreen.fit(font, title, room), start + iconSize + 4, y + 6, 0xFFFFFFFF, false);
    }

    private void smallButton(GuiGraphicsExtractor gui, int left, String label, @Nullable String tooltip,
                             int mouseX, int mouseY, Runnable onClick) {
        Button button = new Button(left, y + 4, 13, 13, onClick);
        boolean hover = button.contains(mouseX, mouseY);
        gui.fill(left, y + 4, left + 13, y + 17, hover ? 0xFF46536F : 0xFF2A3245);
        gui.centeredText(font, label, left + 7, y + 7, 0xFFFFFFFF);
        buttons.add(button);
        if (hover && tooltip != null) {
            gui.setTooltipForNextFrame(font, Component.translatable(tooltip), mouseX, mouseY);
        }
    }

    /** What keeps the quest from being done. */
    private List<Component> notes() {
        List<Component> notes = new ArrayList<>();
        DependencyGraph graph = AshfallQuestsClientState.graph();
        TeamQuestProgress progress = AshfallQuestsClientState.progress();
        long cooldown = AshfallQuestsClientState.cooldownSeconds(quest.id());
        if (progress.isQuestCompleted(quest.id())) {
            if (progress.rewardsBlocked() && AshfallQuestsClientState.hasClaimableReward(quest)) {
                notes.add(Component.translatable("gui.ashfall_quests.rewards_blocked"));
            }
        } else if (graph.isExcluded(quest, progress)) {
            notes.add(Component.translatable("gui.ashfall_quests.excluded"));
        } else if (!graph.areDependenciesMet(quest, progress)) {
            notes.add(Component.translatable("gui.ashfall_quests.locked"));
        } else if (cooldown > 0) {
            notes.add(Component.translatable("gui.ashfall_quests.cooldown", duration(cooldown)));
        }
        return notes;
    }

    private static String duration(long seconds) {
        return seconds >= 3600
                ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    // --------------------------------------------------------- tasks and rewards

    private interface CellDrawer<T> {
        void draw(GuiGraphicsExtractor gui, T value, int x, int y, boolean hover, int mouseX, int mouseY);
    }

    private <T> void drawCells(GuiGraphicsExtractor gui, List<T> values, int left, int top, int columns,
                               int mouseX, int mouseY, CellDrawer<T> drawer) {
        for (int row = 0; row * columns < values.size(); row++) {
            List<T> inRow = values.subList(row * columns, Math.min(values.size(), (row + 1) * columns));
            int cellX = left + (width / 2 - inRow.size() * CELL) / 2;
            int cellY = top + row * CELL;
            for (T value : inRow) {
                boolean hover = mouseX >= cellX && mouseX < cellX + CELL - 2
                        && mouseY >= cellY && mouseY < cellY + CELL - 2;
                gui.fill(cellX, cellY, cellX + CELL - 2, cellY + CELL - 2, hover ? 0xFF3A4763 : 0xFF252C3D);
                drawer.draw(gui, value, cellX, cellY, hover, mouseX, mouseY);
                cellX += CELL;
            }
        }
    }

    private void drawTask(GuiGraphicsExtractor gui, QuestTask task, int cellX, int cellY, boolean hover,
                          int mouseX, int mouseY) {
        TeamQuestProgress progress = AshfallQuestsClientState.progress();
        long done = progress.getTaskProgress(task.id());
        boolean complete = done >= task.maxProgress() || progress.isQuestCompleted(quest.id());
        boolean open = !complete && AshfallQuestsClientState.graph().canStart(task, quest, progress);
        Picture icon = QuestLabels.current(QuestLabels.pictures(task));
        icon.draw(gui, cellX + 2, cellY + 2, 16);
        gui.outline(cellX, cellY, CELL - 2, CELL - 2, complete ? 0xFF47C971 : open ? 0xFF59637A : 0xFF333A49);
        if (task.maxProgress() > 1) {
            corner(gui, QuestBookScreen.compact(task.maxProgress()), cellX, cellY);
        }
        if (complete) {
            gui.nextStratum();
            Picture.own("check").draw(gui, cellX + 12, cellY - 2, 9);
        }

        boolean handIn = handsIn(task);
        if (hover) {
            List<Component> lines = new ArrayList<>();
            lines.add(QuestLabels.title(task));
            if (task.maxProgress() > 1 && !complete) {
                lines.add(Component.literal(String.format("%,d / %,d", done, task.maxProgress()))
                        .withStyle(ChatFormatting.GRAY));
            }
            if (task.optionalTask()) {
                lines.add(Component.translatable("gui.ashfall_quests.optional").withStyle(ChatFormatting.GRAY));
            }
            if (task instanceof QuestTask.ItemTask item) {
                if (item.consumeItems()) {
                    lines.add(Component.translatable("gui.ashfall_quests.consumes_items")
                            .withStyle(ChatFormatting.GRAY));
                }
                if (item.onlyFromCrafting()) {
                    lines.add(Component.translatable("gui.ashfall_quests.only_from_crafting")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
            if (open && handIn) {
                lines.add(Component.translatable("gui.ashfall_quests.click_to_submit")
                        .withStyle(ChatFormatting.YELLOW));
            }
            gui.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
            hoveredItem = icon.item();
        }
        buttons.add(new Button(cellX, cellY, CELL - 2, CELL - 2, () -> {
            if (open && handIn) {
                ClientPacketDistributor.sendToServer(new SubmitTaskPayload(task.id()));
            } else {
                showItems(task);
            }
        }));
    }

    /** Returns true if a click on the task does something in the game. */
    private static boolean handsIn(QuestTask task) {
        return switch (task) {
            case QuestTask.CheckmarkTask ignored -> true;
            case QuestTask.ItemTask item -> item.consumeItems() || item.taskScreenOnly();
            case QuestTask.FluidTask ignored -> true;
            case QuestTask.CustomTask ignored -> true;
            case WorldTask world -> world.kind() == WorldTask.Kind.ENERGY || world.kind() == WorldTask.Kind.XP;
            default -> false;
        };
    }

    private void showItems(QuestTask task) {
        if (!(task instanceof QuestTask.ItemTask)) {
            return;
        }
        List<Picture> items = QuestLabels.pictures(task);
        if (items.size() == 1) {
            RecipeViewerBridge.showRecipes(items.getFirst().item(), false);
        } else {
            screen.show(new ListPopup(QuestLabels.title(task), items.stream().map(item -> new ListPopup.Row(
                    item, item.item().getHoverName(),
                    () -> RecipeViewerBridge.showRecipes(item.item(), false))).toList()));
        }
    }

    private void drawReward(GuiGraphicsExtractor gui, QuestReward reward, int cellX, int cellY, boolean hover,
                            int mouseX, int mouseY) {
        boolean claimable = AshfallQuestsClientState.isClaimable(quest, reward);
        boolean claimed = AshfallQuestsClientState.isRewardClaimedLocally(reward.id());
        Picture icon = QuestLabels.current(QuestLabels.pictures(reward));
        icon.draw(gui, cellX + 2, cellY + 2, 16);
        gui.outline(cellX, cellY, CELL - 2, CELL - 2, claimed ? 0xFF47C971 : claimable ? 0xFFF5B731 : 0xFF333A49);
        if (reward instanceof QuestReward.ItemReward item && item.count() > 1) {
            corner(gui, QuestBookScreen.compact(item.count()), cellX, cellY);
        } else if (reward instanceof QuestReward.XpReward xp) {
            corner(gui, QuestBookScreen.compact(Math.max(xp.xp(), xp.xpLevels())), cellX, cellY);
        }
        if (claimed) {
            gui.nextStratum();
            Picture.own("check").draw(gui, cellX + 12, cellY - 2, 9);
        }
        if (hover) {
            gui.setComponentTooltipForNextFrame(font, rewardTooltip(reward, icon, claimable, claimed),
                    mouseX, mouseY);
            hoveredItem = icon.item();
        }
        if (claimable) {
            buttons.add(new Button(cellX, cellY, CELL - 2, CELL - 2, () -> claim(reward)));
        }
    }

    private List<Component> rewardTooltip(QuestReward reward, Picture icon, boolean claimable, boolean claimed) {
        List<Component> lines = new ArrayList<>();
        lines.add(QuestLabels.title(reward));
        if (reward instanceof QuestReward.ItemReward && !icon.item().isEmpty()) {
            List<Component> item = Screen.getTooltipFromItem(Minecraft.getInstance(), icon.item());
            lines.addAll(item.subList(Math.min(1, item.size()), item.size()));
        }
        RewardTable table = tableOf(reward);
        if (table != null && !table.hideTooltip()) {
            double total = table.emptyWeight() + table.entries().stream().mapToDouble(RewardTable.Entry::weight).sum();
            boolean drawn = !(reward instanceof QuestReward.ChoiceReward || reward instanceof QuestReward.AllTableReward);
            for (RewardTable.Entry entry : table.entries().subList(0, Math.min(10, table.entries().size()))) {
                String chance = !drawn || total <= 0 ? "" : entry.weight() == 0 ? " [100%]"
                        : String.format(" [%.1f%%]", entry.weight() * 100 / total);
                lines.add(Component.literal("- ").append(QuestLabels.title(entry)).append(chance)
                        .withStyle(ChatFormatting.GRAY));
            }
            if (table.entries().size() > 10) {
                lines.add(Component.translatable("gui.ashfall_quests.more", table.entries().size() - 10)
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (reward.teamReward()) {
            lines.add(Component.translatable("gui.ashfall_quests.team_reward").withStyle(ChatFormatting.BLUE));
        }
        if (!QuestProgressEngine.canGive(AshfallQuestsClientState.book(), reward, GameItems::exists)) {
            lines.add(Component.translatable("gui.ashfall_quests.reward_missing").withStyle(ChatFormatting.RED));
        } else if (claimed) {
            lines.add(Component.translatable("gui.ashfall_quests.claimed").withStyle(ChatFormatting.GREEN));
        } else if (claimable) {
            lines.add(Component.translatable("gui.ashfall_quests.click_to_claim").withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }

    @Nullable
    private static RewardTable tableOf(QuestReward reward) {
        QuestBook book = AshfallQuestsClientState.book();
        return switch (reward) {
            case QuestReward.LootReward loot -> book.rewardTable(loot.tableId());
            case QuestReward.RandomReward random -> book.rewardTable(random.tableId());
            case QuestReward.ChoiceReward choice -> book.rewardTable(choice.tableId());
            case QuestReward.AllTableReward all -> book.rewardTable(all.tableId());
            default -> null;
        };
    }

    private void claim(QuestReward reward) {
        RewardTable table = tableOf(reward);
        if (!(reward instanceof QuestReward.ChoiceReward) || table == null) {
            ClientPacketDistributor.sendToServer(new ClaimRewardPayload(reward.id(), false, -1));
            return;
        }
        List<ListPopup.Row> rows = new ArrayList<>();
        for (int i = 0; i < table.entries().size(); i++) {
            int choice = i;
            RewardTable.Entry entry = table.entries().get(i);
            rows.add(new ListPopup.Row(QuestLabels.picture(entry), QuestLabels.title(entry), () -> {
                ClientPacketDistributor.sendToServer(new ClaimRewardPayload(reward.id(), false, choice));
                screen.show(null);
            }));
        }
        screen.show(new ListPopup(QuestLabels.title(reward), rows));
    }

    private void corner(GuiGraphicsExtractor gui, String text, int cellX, int cellY) {
        gui.nextStratum();
        gui.pose().pushMatrix();
        gui.pose().translate(cellX + CELL - 3, cellY + CELL - 3);
        float scale = text.length() > 3 ? 0.5F : text.length() > 2 ? 0.7F : 1.0F;
        gui.pose().scale(scale, scale);
        gui.text(font, text, -font.width(text), -8, 0xFFFFFFFF, true);
        gui.pose().popMatrix();
    }

    // ------------------------------------------------------- quests before, after

    private List<QuestDefinition> before() {
        Map<String, QuestDefinition> out = new LinkedHashMap<>();
        for (String id : quest.dependencies()) {
            addVisible(out, AshfallQuestsClientState.book().resolveDependencyToQuest(id));
        }
        return List.copyOf(out.values());
    }

    private List<QuestDefinition> after() {
        Map<String, QuestDefinition> out = new LinkedHashMap<>();
        for (String id : AshfallQuestsClientState.graph().directDependents(quest.id())) {
            addVisible(out, AshfallQuestsClientState.book().quest(id));
        }
        return List.copyOf(out.values());
    }

    private static void addVisible(Map<String, QuestDefinition> out, @Nullable QuestDefinition quest) {
        if (quest != null && AshfallQuestsClientState.graph().isVisible(quest, AshfallQuestsClientState.progress())
                && !AshfallQuestsClientState.book().ownerChapter(quest.id()).alwaysInvisible()) {
            out.put(quest.id(), quest);
        }
    }

    private void openOneOf(String title, List<QuestDefinition> quests) {
        if (quests.size() == 1) {
            screen.open(quests.getFirst().id());
            return;
        }
        screen.show(new ListPopup(Component.translatable(title), quests.stream().map(q -> new ListPopup.Row(
                QuestLabels.pictures(q).getFirst(), QuestLabels.title(q), () -> screen.open(q.id()))).toList()));
    }

    // -------------------------------------------------------------- description

    private void layOutDescription(int room) {
        if (room == layoutWidth && page == layoutPage) {
            return;
        }
        layoutWidth = room;
        layoutPage = page;
        List<Placed> out = new ArrayList<>();
        int top = 0;
        for (QuestText.Block block : pages.get(page)) {
            switch (block) {
                case QuestText.Block.Text text -> {
                    List<FormattedCharSequence> lines = font.split(text.text(), room);
                    for (FormattedCharSequence line : lines) {
                        out.add(new Placed(line, null, 0, top, font.width(line), LINE));
                        top += LINE;
                    }
                    if (lines.isEmpty()) {
                        top += LINE;
                    }
                }
                case QuestText.Block.Picture picture -> {
                    double scale = picture.fit() || picture.width() > room ? (double) room / picture.width() : 1.0;
                    int w = Math.max(1, (int) (picture.width() * scale));
                    int h = Math.max(1, (int) (picture.height() * scale));
                    int left = picture.align() < 0 ? 0 : picture.align() == 0 ? (room - w) / 2 : room - w;
                    out.add(new Placed(null, picture, left, top, w, h));
                    top += h + 2;
                }
            }
        }
        // A description of nothing but empty lines takes no room.
        layout = out;
        layoutHeight = out.isEmpty() ? 0 : top;
    }

    private void drawDescription(GuiGraphicsExtractor gui, int top, int bottom, int mouseX, int mouseY) {
        int room = bottom - top;
        maxScroll = Math.max(0, layoutHeight - room);
        scroll = Math.clamp(scroll, 0, maxScroll);
        if (layout.isEmpty() || room <= 0) {
            return;
        }
        gui.enableScissor(x + 1, top, x + width - 1, bottom);
        for (Placed part : layout) {
            int partY = top + part.y() - scroll;
            if (partY + part.height() < top || partY > bottom) {
                continue;
            }
            int partX = x + PAD + part.x();
            if (part.picture() != null) {
                new Picture.OfTexture(part.picture().texture())
                        .draw(gui, partX, partY, part.width(), part.height(), 0xFFFFFFFF);
            } else {
                gui.text(font, part.text(), partX, partY, 0xFFE5EAF2, false);
                if (mouseY >= Math.max(top, partY) && mouseY < Math.min(bottom, partY + part.height())) {
                    hoveredStyle = styleAt(part.text(), partX, partY, mouseX, mouseY);
                }
            }
        }
        gui.disableScissor();
        if (maxScroll > 0) {
            int barHeight = Math.max(10, room * room / layoutHeight);
            int barY = top + (room - barHeight) * scroll / maxScroll;
            gui.fill(x + width - 4, top, x + width - 2, bottom, 0xFF252C3D);
            gui.fill(x + width - 4, barY, x + width - 2, barY + barHeight, 0xFF6B7894);
        }
        if (hoveredStyle != null) {
            gui.componentHoverEffect(font, hoveredStyle, mouseX, mouseY);
        }
    }

    @Nullable
    private Style styleAt(FormattedCharSequence line, int left, int top, int mouseX, int mouseY) {
        Style[] found = new Style[1];
        ActiveTextCollector.findElementUnderCursor(
                new GuiTextRenderState(font, line, new Matrix3x2f(), left, top, 0xFFFFFFFF, 0, true, true, null),
                mouseX, mouseY, style -> found[0] = style);
        return found[0];
    }

    private void drawPageButtons(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        int top = y + height - 17;
        gui.centeredText(font, (page + 1) + " / " + pages.size(), x + width / 2, top + 3, 0xFFAAB4C4);
        pageButton(gui, x + width / 2 - 45, top, "<", -1, mouseX, mouseY);
        pageButton(gui, x + width / 2 + 31, top, ">", 1, mouseX, mouseY);
    }

    private void pageButton(GuiGraphicsExtractor gui, int left, int top, String label, int step,
                            int mouseX, int mouseY) {
        if (page + step < 0 || page + step >= pages.size()) {
            return;
        }
        Button button = new Button(left, top, 14, 13, () -> turnPage(step));
        gui.fill(left, top, left + 14, top + 13, button.contains(mouseX, mouseY) ? 0xFF46536F : 0xFF2A3245);
        gui.centeredText(font, label, left + 7, top + 3, 0xFFFFFFFF);
        buttons.add(button);
    }

    private void turnPage(int step) {
        page = Math.clamp(page + step, 0, pages.size() - 1);
        scroll = 0;
    }

    // ------------------------------------------------------------------- input

    /** Returns true if the click was outside of the window, which closes it. */
    boolean click(double mouseX, double mouseY) {
        for (Button button : buttons) {
            if (button.contains(mouseX, mouseY)) {
                button.onClick().run();
                return false;
            }
        }
        if (hoveredStyle != null && hoveredStyle.getClickEvent() != null) {
            screen.follow(hoveredStyle.getClickEvent());
            return false;
        }
        return mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height;
    }

    /** Scrolls the description; at its end the next page follows. */
    void scroll(double amount) {
        if (maxScroll == 0 && pages.size() > 1) {
            turnPage(amount < 0 ? 1 : -1);
        } else {
            scroll = Math.clamp(scroll - (int) (amount * 2 * LINE), 0, maxScroll);
        }
    }
}
