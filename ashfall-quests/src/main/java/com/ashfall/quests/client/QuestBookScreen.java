package com.ashfall.quests.client;

import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.engine.QuestState;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.ChapterGroup;
import com.ashfall.quests.model.ChapterImage;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestLink;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.network.ClaimRewardPayload;
import com.ashfall.quests.neoforge.GameItems;
import com.ashfall.quests.search.QuestFuzzySearch;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The quest book: chapters on the left, the quests of the chosen chapter on a map that can be moved and zoomed, and
 * the window of a quest above it.
 */
public final class QuestBookScreen extends Screen {

    private static final int TOP_BAR = 24;
    private static final int SIDEBAR = 150;
    private static final int ROW = 18;
    /** Width of a quest of size 1 at normal zoom; the grid has {@link QuestGraphCamera#BASE_GRID_PIXELS}. */
    private static final double QUEST_SIZE = 24.0;
    private static final int MAX_SEARCH_RESULTS = 12;

    // Kept while the game runs, so the book opens where it was closed.
    private static final QuestGraphCamera CAMERA = new QuestGraphCamera();
    private static final Set<String> COLLAPSED_GROUPS = new HashSet<>();
    private static String lastChapterId = "";
    private static boolean sidebarOpen = true;

    private record Row(int x, int y, int width, int height, Runnable onClick) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    /** A quest on the map, either itself or as a link from another chapter. */
    private record Node(QuestDefinition quest, double x, double y, double size, String shape, boolean link) {
    }

    private record Line(Node from, Node to, boolean complete, boolean hidden) {
    }

    private final List<Row> rows = new ArrayList<>();
    private List<ChapterDefinition> chapters = List.of();
    private List<Node> nodes = List.of();
    private List<Line> lines = List.of();
    private int claimable;
    private int cachedVersion = -1;
    @Nullable
    private ChapterDefinition cachedChapter;

    @Nullable
    private ChapterDefinition chapter;
    @Nullable
    private Node hoveredNode;
    @Nullable
    private ChapterImage hoveredImage;
    @Nullable
    private QuestPopup popup;
    @Nullable
    private ListPopup list;
    private String openWhenLoaded = "";
    private boolean dragging;
    private int sidebarScroll;
    private int sidebarHeight;

    private EditBox searchBox;
    private List<QuestFuzzySearch.SearchResult> searchResults = List.of();

    public QuestBookScreen() {
        super(Component.translatable("screen.ashfall_quests.book.title"));
    }

    @Override
    protected void init() {
        super.init();
        int searchWidth = Math.clamp(this.width / 4, 90, 200);
        searchBox = new EditBox(this.font, this.width - searchWidth - 88, 3, searchWidth, 18,
                Component.translatable("screen.ashfall_quests.search"));
        searchBox.setHint(Component.translatable("screen.ashfall_quests.search_hint"));
        searchBox.setResponder(this::search);
        addRenderableWidget(searchBox);
        update();
        if (chapter == null && !chapters.isEmpty()) {
            QuestBook book = AshfallQuestsClientState.book();
            ChapterDefinition last = book.chapterById(lastChapterId).filter(chapters::contains).orElse(null);
            if (last != null) {
                chapter = last;
            } else {
                select(chapters.getFirst());
            }
        }
    }

    /** A new version of the book has arrived from the server. */
    void onBookChanged() {
        String questId = popup == null ? "" : popup.quest().id();
        popup = null;
        list = null;
        chapter = null;
        cachedVersion = -1;
        clearWidgets();
        init();
        if (!openWhenLoaded.isEmpty() || !questId.isEmpty()) {
            open(openWhenLoaded.isEmpty() ? questId : openWhenLoaded);
        }
    }

    // -------------------------------------------------------------- navigation

    /** Opens a chapter, or the quest to which {@code id} belongs. */
    void open(String id) {
        String clean = (id.startsWith("#") ? id.substring(1) : id).trim();
        QuestBook book = AshfallQuestsClientState.book();
        if (book.chapters().isEmpty()) {
            openWhenLoaded = clean;
            return;
        }
        openWhenLoaded = "";
        list = null;
        QuestDefinition quest = book.resolveDependencyToQuest(clean);
        if (quest == null) {
            book.chapterById(clean).or(() -> book.chapterByFilename(clean)).ifPresent(found -> {
                popup = null;
                select(found);
            });
            return;
        }
        ChapterDefinition owner = book.ownerChapter(quest.id());
        if (chapter != owner) {
            chapter = owner;
            lastChapterId = owner.id();
        }
        CAMERA.focusOn(quest.x(), quest.y(), CAMERA.targetZoom());
        openPopup(quest);
    }

    private void openPopup(QuestDefinition quest) {
        if (AshfallQuestsClientState.graph().areDetailsVisible(quest, AshfallQuestsClientState.progress())) {
            popup = new QuestPopup(this, this.font, quest);
        }
    }

    void closePopup() {
        popup = null;
    }

    void show(@Nullable ListPopup newList) {
        list = newList;
    }

    private void select(ChapterDefinition target) {
        chapter = target;
        lastChapterId = target.id();
        String focus = target.autofocusId();
        QuestDefinition quest = focus == null ? null : AshfallQuestsClientState.book().resolveDependencyToQuest(focus);
        if (quest != null) {
            CAMERA.snapTo(quest.x(), quest.y(), CAMERA.targetZoom());
        } else {
            CAMERA.centerOn(target);
        }
    }

    private void selectNext(int step) {
        int index = chapters.indexOf(chapter);
        if (!chapters.isEmpty()) {
            select(chapters.get(Math.floorMod(index + step, chapters.size())));
            popup = null;
        }
    }

    /** Follows a link in a description. */
    void follow(ClickEvent event) {
        if (event instanceof ClickEvent.RunCommand(String command) && command.startsWith(QuestText.OPEN_COMMAND)) {
            open(command.substring(QuestText.OPEN_COMMAND.length()));
        } else {
            defaultHandleGameClickEvent(event, this.minecraft, this);
        }
    }

    private void clickImage(ChapterImage image) {
        String click = image.click();
        if (click.startsWith("command:")) {
            follow(new ClickEvent.RunCommand(click.substring("command:".length())));
        } else if (click.startsWith("http://") || click.startsWith("https://")) {
            try {
                follow(new ClickEvent.OpenUrl(new URI(click)));
            } catch (URISyntaxException ignored) {
                // A broken address leads nowhere.
            }
        } else {
            open(click);
        }
    }

    private void search(String query) {
        searchResults = query.isBlank() ? List.of()
                : QuestFuzzySearch.search(AshfallQuestsClientState.book(), query, QuestBookScreen::plainText, 0).stream()
                .filter(result -> chapters.contains(result.chapter())
                        && AshfallQuestsClientState.graph()
                        .isVisible(result.quest(), AshfallQuestsClientState.progress()))
                .limit(MAX_SEARCH_RESULTS).toList();
    }

    /** What a text of the book looks like, or the name of the item if it is only an item id. */
    private static String plainText(String raw) {
        if (raw.indexOf(':') > 0 && raw.indexOf(' ') < 0 && GameItems.exists(raw)) {
            return GameItems.stack(raw, Map.of(), 1, Picture.registries()).getHoverName().getString();
        }
        return QuestText.format(raw).getString();
    }

    // -------------------------------------------------------------------- state

    /** Works out again what is visible if the progress, the book or the chapter has changed. */
    private void update() {
        int version = AshfallQuestsClientState.version();
        if (version != cachedVersion) {
            QuestBook book = AshfallQuestsClientState.book();
            TeamQuestProgress progress = AshfallQuestsClientState.progress();
            DependencyGraph graph = AshfallQuestsClientState.graph();
            chapters = book.chapters().stream().filter(ch -> !ch.alwaysInvisible()
                    && (ch.quests().stream().anyMatch(q -> graph.isVisible(q, progress))
                    || !ch.questLinks().isEmpty() || !ch.images().isEmpty())).toList();
            claimable = (int) progress.allCompletedQuests().keySet().stream().map(book::quest)
                    .filter(q -> q != null && AshfallQuestsClientState.hasClaimableReward(q)).count();
        }
        if (version != cachedVersion || chapter != cachedChapter) {
            cachedVersion = version;
            cachedChapter = chapter;
            buildMap();
        }
    }

    private void buildMap() {
        List<Node> newNodes = new ArrayList<>();
        List<Line> newLines = new ArrayList<>();
        nodes = newNodes;
        lines = newLines;
        if (chapter == null) {
            return;
        }
        QuestBook book = AshfallQuestsClientState.book();
        DependencyGraph graph = AshfallQuestsClientState.graph();
        TeamQuestProgress progress = AshfallQuestsClientState.progress();
        for (QuestDefinition quest : chapter.quests()) {
            if (graph.isVisible(quest, progress)) {
                newNodes.add(new Node(quest, quest.x(), quest.y(), quest.size(),
                        quest.effectiveShape(chapter.defaultQuestShape()), false));
            }
        }
        for (QuestLink link : chapter.questLinks()) {
            QuestDefinition quest = book.quest(link.linkedQuestId());
            if (quest != null && graph.isVisible(quest, progress)) {
                newNodes.add(new Node(quest, link.x(), link.y(), link.size(),
                        link.shape() == null ? chapter.defaultQuestShape() : link.shape(), true));
            }
        }
        for (Node to : newNodes) {
            Set<QuestDefinition> parents = new HashSet<>();
            to.quest().dependencies().forEach(id -> parents.add(book.resolveDependencyToQuest(id)));
            for (Node from : newNodes) {
                if (from != to && parents.contains(from.quest())) {
                    newLines.add(new Line(from, to, progress.isQuestCompleted(from.quest().id()),
                            to.quest().hideDependencyLines() || from.quest().hideDependentLines()));
                }
            }
        }
    }

    // ------------------------------------------------------------------ drawing

    private int mapX() {
        return sidebarOpen ? SIDEBAR : 0;
    }

    private int mapWidth() {
        return Math.max(1, this.width - mapX());
    }

    private int mapHeight() {
        return Math.max(1, this.height - TOP_BAR);
    }

    private double screenX(double questX) {
        return CAMERA.worldToScreenX(questX, mapX(), mapWidth());
    }

    private double screenY(double questY) {
        return CAMERA.worldToScreenY(questY, TOP_BAR, mapHeight());
    }

    private static double scale() {
        return QuestGraphCamera.BASE_GRID_PIXELS * CAMERA.zoom();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gui) {
        gui.fill(0, 0, this.width, this.height, 0xF0101319);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui) {
        update();
        CAMERA.step(gui.partialTicks());
        rows.clear();
        int mouseX = gui.mouseX();
        int mouseY = gui.mouseY();
        // What lies under an open window does not react to the mouse.
        boolean free = popup == null && list == null;
        int mapMouseX = free && searchResults.isEmpty() ? mouseX : -1000;
        int mapMouseY = free && searchResults.isEmpty() ? mouseY : -1000;

        drawMap(gui, mapMouseX, mapMouseY);
        gui.nextStratum();
        if (sidebarOpen) {
            drawSidebar(gui, free ? mouseX : -1000, free ? mouseY : -1000);
        }
        drawTopBar(gui, free ? mouseX : -1000, free ? mouseY : -1000);
        super.extractRenderState(gui);
        if (!searchResults.isEmpty()) {
            gui.nextStratum();
            drawSearchResults(gui, mouseX, mouseY);
        }
        if (hoveredNode != null) {
            gui.setComponentTooltipForNextFrame(this.font, tooltip(hoveredNode), mouseX, mouseY);
        } else if (hoveredImage != null && !hoveredImage.hover().isEmpty()) {
            List<Component> text = new ArrayList<>();
            hoveredImage.hover().forEach(line -> text.add(QuestText.format(line)));
            gui.setComponentTooltipForNextFrame(this.font, text, mouseX, mouseY);
        }
        if (popup != null) {
            gui.nextStratum();
            popup.draw(gui, this.width, this.height, list == null ? mouseX : -1000, list == null ? mouseY : -1000);
        }
        if (list != null) {
            gui.nextStratum();
            list.draw(gui, this.font, this.width, this.height, mouseX, mouseY);
        }
    }

    private List<Component> tooltip(Node node) {
        QuestDefinition quest = node.quest();
        TeamQuestProgress progress = AshfallQuestsClientState.progress();
        List<Component> out = new ArrayList<>();
        boolean complete = progress.isQuestCompleted(quest.id());
        double done = quest.tasks().stream()
                .mapToDouble(t -> (double) progress.getTaskProgress(t.id()) / t.maxProgress()).sum();
        Component title = QuestLabels.title(quest);
        out.add(complete || done <= 0 ? title : title.copy().append(Component.literal(
                " " + (int) Math.min(99, done * 100 / quest.tasks().size()) + "%").withStyle(ChatFormatting.DARK_GRAY)));
        if (quest.subtitle() != null) {
            out.add(QuestText.format(quest.subtitle()).withStyle(ChatFormatting.GRAY));
        }
        if (node.link()) {
            ChapterDefinition owner = AshfallQuestsClientState.book().ownerChapter(quest.id());
            out.add(Component.translatable("gui.ashfall_quests.link", QuestText.format(owner.title()))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        if (quest.optional()) {
            out.add(Component.literal("[").append(Component.translatable("gui.ashfall_quests.optional")).append("]")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (quest.canRepeat()) {
            out.add(Component.translatable("gui.ashfall_quests.repeatable").withStyle(ChatFormatting.GRAY));
        }
        if (!complete && AshfallQuestsClientState.graph().evaluateState(quest, progress) == QuestState.LOCKED) {
            out.add(Component.translatable("gui.ashfall_quests.locked").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (AshfallQuestsClientState.hasClaimableReward(quest)) {
            out.add(Component.translatable("gui.ashfall_quests.unclaimed").withStyle(ChatFormatting.GOLD));
        }
        return out;
    }

    private void drawTopBar(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        gui.fill(0, 0, this.width, TOP_BAR, 0xFF1A1F2B);
        gui.horizontalLine(0, this.width, TOP_BAR - 1, 0xFF31394D);
        button(gui, 4, 20, sidebarOpen ? "<" : ">", 0xFF252C3D, mouseX, mouseY, () -> sidebarOpen = !sidebarOpen);

        Component title = chapter == null ? QuestText.format(AshfallQuestsClientState.book().title())
                : QuestText.format(chapter.title());
        gui.text(this.font, fit(this.font, title, searchBox.getX() - 36), 30, 8, 0xFFF5B731, false);

        Component claim = Component.translatable("gui.ashfall_quests.claim_all");
        int x = this.width - 84;
        boolean any = claimable > 0;
        boolean hover = any && mouseX >= x && mouseX < x + 80 && mouseY >= 3 && mouseY < 21;
        gui.fill(x, 3, x + 80, 21, hover ? 0xFF2E7D4A : any ? 0xFF215A36 : 0xFF252C3D);
        gui.centeredText(this.font, fit(this.font, claim, 76), x + 40, 8, any ? 0xFFFFFFFF : 0xFF6E778A);
        if (any) {
            rows.add(new Row(x, 3, 80, 18,
                    () -> ClientPacketDistributor.sendToServer(new ClaimRewardPayload("", true, -1))));
        }
    }

    private void button(GuiGraphicsExtractor gui, int x, int width, String label, int color, int mouseX, int mouseY,
                        Runnable onClick) {
        Row row = new Row(x, 3, width, 18, onClick);
        gui.fill(x, 3, x + width, 21, row.contains(mouseX, mouseY) ? 0xFF46536F : color);
        gui.centeredText(this.font, label, x + width / 2, 8, 0xFFFFFFFF);
        rows.add(row);
    }

    private void drawSidebar(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        gui.fill(0, TOP_BAR, SIDEBAR, this.height, 0xF4161A24);
        gui.verticalLine(SIDEBAR - 1, TOP_BAR, this.height, 0xFF2D3548);
        sidebarScroll = Math.clamp(sidebarScroll, 0, Math.max(0, sidebarHeight - mapHeight()));
        int top = TOP_BAR + 3 - sidebarScroll;
        int y = top;
        gui.enableScissor(0, TOP_BAR, SIDEBAR - 1, this.height);
        for (ChapterDefinition ch : chapters) {
            if (ch.groupId().isEmpty()) {
                y = drawChapter(gui, ch, 4, y, mouseX, mouseY);
            }
        }
        for (ChapterGroup group : AshfallQuestsClientState.book().chapterGroups()) {
            List<ChapterDefinition> inGroup = chapters.stream().filter(c -> c.groupId().equals(group.id())).toList();
            if (inGroup.isEmpty()) {
                continue;
            }
            boolean open = !COLLAPSED_GROUPS.contains(group.id());
            boolean hover = isOver(mouseX, mouseY, y);
            gui.fill(1, y, SIDEBAR - 2, y + ROW - 2, hover ? 0xFF2B3347 : 0xFF202636);
            gui.text(this.font, open ? "v" : ">", 5, y + 4, 0xFF9FB4D6, false);
            gui.text(this.font, fit(this.font, QuestText.format(group.title()), SIDEBAR - 22), 15, y + 4,
                    0xFFCFD8E6, false);
            addSidebarRow(y, () -> {
                if (!COLLAPSED_GROUPS.remove(group.id())) {
                    COLLAPSED_GROUPS.add(group.id());
                }
            });
            y += ROW;
            if (open) {
                for (ChapterDefinition ch : inGroup) {
                    y = drawChapter(gui, ch, 10, y, mouseX, mouseY);
                }
            }
        }
        gui.disableScissor();
        sidebarHeight = y - top + 6;
    }

    private int drawChapter(GuiGraphicsExtractor gui, ChapterDefinition ch, int indent, int y, int mouseX, int mouseY) {
        if (y + ROW > TOP_BAR && y < this.height) {
            boolean selected = ch == chapter;
            boolean hover = isOver(mouseX, mouseY, y);
            if (selected || hover) {
                gui.fill(1, y, SIDEBAR - 2, y + ROW, selected ? 0xFF2F3A54 : 0xFF232A3B);
            }
            Picture icon = Picture.of(ch.icon());
            (icon == null ? defaultIcon(ch) : icon).draw(gui, indent, y + 1, 16);

            TeamQuestProgress progress = AshfallQuestsClientState.progress();
            List<QuestDefinition> counted = ch.quests().stream().filter(q -> !q.optional()).toList();
            long done = counted.stream().filter(q -> progress.isQuestCompleted(q.id())).count();
            boolean complete = AshfallQuestsClientState.graph().isChapterCompleted(ch, progress);
            boolean unclaimed = ch.quests().stream().anyMatch(AshfallQuestsClientState::hasClaimableReward);
            String percent = complete || counted.isEmpty() ? "" : done * 100 / counted.size() + "%";
            int right = SIDEBAR - 5;
            if (complete || unclaimed) {
                right -= 9;
                Picture.own(unclaimed ? "alert" : "check").draw(gui, right, y + 5, 8);
            } else if (done > 0) {
                right -= this.font.width(percent);
                gui.text(this.font, percent, right, y + 5, 0xFF8A96AD, false);
            }
            Component title = QuestText.format(ch.title());
            gui.text(this.font, fit(this.font, title, right - indent - 23), indent + 20, y + 5,
                    complete ? 0xFF7BE89A : selected ? 0xFFFFFFFF : 0xFFC8D0DE, false);
            if (hover) {
                List<Component> tip = new ArrayList<>();
                tip.add(title);
                ch.subtitle().forEach(s -> tip.add(QuestText.format(s).withStyle(ChatFormatting.GRAY)));
                if (!percent.isEmpty()) {
                    tip.add(Component.literal(percent).withStyle(ChatFormatting.DARK_GRAY));
                }
                gui.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
            }
        }
        addSidebarRow(y, () -> select(ch));
        return y + ROW;
    }

    private static Picture defaultIcon(ChapterDefinition ch) {
        return ch.quests().isEmpty() ? Picture.of(Items.BOOK)
                : QuestLabels.current(QuestLabels.pictures(ch.quests().getFirst()));
    }

    private static boolean isOver(int mouseX, int mouseY, int rowY) {
        return mouseX >= 0 && mouseX < SIDEBAR - 1 && mouseY >= Math.max(TOP_BAR, rowY) && mouseY < rowY + ROW;
    }

    private void addSidebarRow(int y, Runnable onClick) {
        int top = Math.max(TOP_BAR, y);
        rows.add(new Row(0, top, SIDEBAR - 1, Math.max(0, y + ROW - top), onClick));
    }

    private void drawMap(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        hoveredNode = null;
        hoveredImage = null;
        gui.enableScissor(mapX(), TOP_BAR, this.width, this.height);
        if (chapter == null) {
            gui.centeredText(this.font, Component.translatable("gui.ashfall_quests.empty"),
                    mapX() + mapWidth() / 2, TOP_BAR + mapHeight() / 2, 0xFF8892A4);
            gui.disableScissor();
            return;
        }
        boolean over = mouseX >= mapX() && mouseY >= TOP_BAR;
        for (ChapterImage image : chapter.images()) {
            if (image.dependency() == null || AshfallQuestsClientState.graph()
                    .isDependencySatisfied(image.dependency(), AshfallQuestsClientState.progress())) {
                drawImage(gui, image, over, mouseX, mouseY);
            }
        }
        if (over) {
            for (Node node : nodes) {
                double half = QUEST_SIZE * CAMERA.zoom() * node.size() / 2;
                if (Math.abs(mouseX - screenX(node.x())) <= half && Math.abs(mouseY - screenY(node.y())) <= half) {
                    hoveredNode = node;
                    hoveredImage = null;
                }
            }
        }
        gui.nextStratum();
        for (Line line : lines) {
            boolean before = line.to() == hoveredNode;
            boolean after = line.from() == hoveredNode;
            if (!line.hidden() || before || after) {
                drawLine(gui, line, before ? 0xFF35C7D6 : after ? 0xFFE8C547 : line.complete() ? 0xC047C971 : 0xA05A6478,
                        before || after ? 2.6 : 1.8);
            }
        }
        gui.nextStratum();
        nodes.forEach(node -> drawNode(gui, node));
        gui.disableScissor();
    }

    private void drawImage(GuiGraphicsExtractor gui, ChapterImage image, boolean over, int mouseX, int mouseY) {
        Picture picture = Picture.texture(image.image());
        if (!picture.exists()) {
            return;
        }
        double width = image.width() * scale();
        double height = image.height() * scale();
        double x = screenX(image.x());
        double y = screenY(image.y());
        double left = image.alignToCorner() ? 0 : -width / 2;
        double top = image.alignToCorner() ? 0 : -height / 2;
        gui.pose().pushMatrix();
        gui.pose().translate((float) x, (float) y);
        gui.pose().rotate((float) Math.toRadians(image.rotation()));
        picture.draw(gui, left, top, width, height, image.alpha() << 24 | image.color());
        gui.pose().popMatrix();
        if (over && (!image.hover().isEmpty() || !image.click().isEmpty())
                && mouseX >= x + left && mouseX < x + left + width && mouseY >= y + top && mouseY < y + top + height) {
            hoveredImage = image;
        }
    }

    private void drawLine(GuiGraphicsExtractor gui, Line line, int color, double thickness) {
        double fromX = screenX(line.from().x());
        double fromY = screenY(line.from().y());
        double dx = screenX(line.to().x()) - fromX;
        double dy = screenY(line.to().y()) - fromY;
        gui.pose().pushMatrix();
        gui.pose().translate((float) fromX, (float) fromY);
        gui.pose().rotate((float) Math.atan2(dy, dx));
        gui.pose().scale((float) Math.hypot(dx, dy), (float) (thickness * Math.max(0.5, CAMERA.zoom())));
        gui.pose().translate(0.0F, -0.5F);
        gui.fill(0, 0, 1, 1, color);
        gui.pose().popMatrix();
    }

    private void drawNode(GuiGraphicsExtractor gui, Node node) {
        QuestDefinition quest = node.quest();
        double size = QUEST_SIZE * CAMERA.zoom() * node.size();
        double x = screenX(node.x()) - size / 2;
        double y = screenY(node.y()) - size / 2;
        if (x + size < mapX() || x > this.width || y + size < TOP_BAR || y > this.height) {
            return;
        }
        DependencyGraph graph = AshfallQuestsClientState.graph();
        TeamQuestProgress progress = AshfallQuestsClientState.progress();
        boolean complete = progress.isQuestCompleted(quest.id());
        boolean open = complete || graph.canStart(quest, progress);
        boolean started = !complete && quest.tasks().stream().map(QuestTask::id)
                .anyMatch(id -> progress.getTaskProgress(id) > 0L);
        boolean hover = node == hoveredNode;
        if (!node.shape().equals("none")) {
            int fill = complete ? 0xF0234A33 : started ? 0xF0453B1C : open ? 0xF02A3550 : 0xF01C2029;
            int edge = complete ? 0xFF55D37F : started ? 0xFFF0C04A : open ? 0xFF7FB2FF : 0xFF4A5264;
            shape(node.shape(), "fill").draw(gui, x, y, size, size, hover ? brighter(fill) : fill);
            shape(node.shape(), "edge").draw(gui, x, y, size, size, hover ? 0xFFFFFFFF : edge);
        }
        double iconSize = size * 2.0 / 3.0 * quest.iconScale();
        QuestLabels.current(QuestLabels.pictures(quest))
                .draw(gui, x + (size - iconSize) / 2, y + (size - iconSize) / 2, iconSize);

        String badge = AshfallQuestsClientState.hasClaimableReward(quest) ? "alert"
                : complete ? "check"
                : !open && !quest.hideLockIcon() && AshfallQuestsClientState.book().settings().showLockIcons()
                ? "lock" : null;
        if (badge != null) {
            double badgeSize = Math.max(5.0, size / 3.0);
            gui.nextStratum();
            Picture.own(badge).draw(gui, x + size - badgeSize * 0.9, y - badgeSize * 0.1, badgeSize);
        }
    }

    private static final Set<String> SHAPES = Set.of("circle", "square", "rsquare", "diamond", "pentagon",
            "hexagon", "octagon", "heart", "gear");

    private static Picture shape(String shape, String part) {
        return Picture.own("shape/" + (SHAPES.contains(shape) ? shape : "circle") + "_" + part);
    }

    private static int brighter(int color) {
        return color & 0xFF000000 | (color >> 16 & 0xFF) * 3 / 2 << 16
                | (color >> 8 & 0xFF) * 3 / 2 << 8 | (color & 0xFF) * 3 / 2;
    }

    private void drawSearchResults(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        int width = Math.max(220, searchBox.getWidth());
        int x = Math.max(2, searchBox.getX() + searchBox.getWidth() - width);
        int y = TOP_BAR;
        gui.fill(x, y, x + width, y + searchResults.size() * ROW + 2, 0xFA1A202E);
        gui.outline(x, y, width, searchResults.size() * ROW + 2, 0xFF59637A);
        y++;
        for (QuestFuzzySearch.SearchResult result : searchResults) {
            Row row = new Row(x, y, width, ROW, () -> {
                searchBox.setValue("");
                open(result.quest().id());
            });
            if (row.contains(mouseX, mouseY)) {
                gui.fill(x + 1, y, x + width - 1, y + ROW, 0xFF2B364F);
            }
            QuestLabels.current(QuestLabels.pictures(result.quest())).draw(gui, x + 3, y + 1, 16);
            FormattedCharSequence chapterTitle = fit(this.font, QuestText.format(result.chapter().title()), 70);
            int right = x + width - 4 - this.font.width(chapterTitle);
            gui.text(this.font, chapterTitle, right, y + 5, 0xFF8A96AD, false);
            gui.text(this.font, fit(this.font, QuestLabels.title(result.quest()), right - x - 27), x + 23, y + 5,
                    0xFFFFFFFF, false);
            rows.add(row);
            y += ROW;
        }
    }

    /** Cuts a text to a width, with dots at the end if something is missing. */
    static FormattedCharSequence fit(Font font, Component text, int width) {
        if (font.width(text) <= width) {
            return text.getVisualOrderText();
        }
        FormattedText cut = font.substrByWidth(text, Math.max(0, width - font.width("...")));
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of("...")));
    }

    /** 1500 as "1.5k", short enough for a corner of an icon. */
    static String compact(long number) {
        if (number < 1000) {
            return String.valueOf(number);
        }
        double value = number;
        String unit = "";
        for (String next : new String[]{"k", "M", "G", "T", "P"}) {
            if (value < 1000) {
                break;
            }
            value /= 1000;
            unit = next;
        }
        return (value < 10 && value != Math.floor(value)
                ? String.format(java.util.Locale.ROOT, "%.1f", Math.floor(value * 10) / 10)
                : String.valueOf((long) value)) + unit;
    }

    // -------------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (list != null) {
            ListPopup shown = list;
            if (event.isLeftMouse() && shown.click(mouseX, mouseY)) {
                list = null;
            }
            return true;
        }
        if (popup != null) {
            if (event.isLeftMouse() && popup.click(mouseX, mouseY)) {
                popup = null;
            }
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        setFocused(null);
        // The last one drawn lies on top.
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).contains(mouseX, mouseY)) {
                rows.get(i).onClick().run();
                return true;
            }
        }
        if (mouseX < mapX() || mouseY < TOP_BAR) {
            return false;
        }
        if (event.isLeftMouse() && hoveredNode != null) {
            openPopup(hoveredNode.quest());
        } else if (event.isLeftMouse() && hoveredImage != null && !hoveredImage.click().isEmpty()) {
            clickImage(hoveredImage);
        } else {
            dragging = true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging) {
            CAMERA.panByScreenPixels(dragX, dragY);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (list != null) {
            list.scroll(scrollY);
        } else if (popup != null) {
            popup.scroll(scrollY);
        } else if (sidebarOpen && mouseX < SIDEBAR) {
            sidebarScroll -= (int) (scrollY * ROW);
        } else if (mouseY >= TOP_BAR) {
            CAMERA.zoomAtScreenPoint(scrollY, mouseX, mouseY, mapX(), TOP_BAR, mapWidth(), mapHeight());
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape() && (list != null || popup != null || !searchResults.isEmpty())) {
            if (list != null) {
                list = null;
            } else if (popup != null) {
                popup = null;
            } else {
                searchBox.setValue("");
            }
            return true;
        }
        int key = event.key();
        if (key == InputConstants.KEY_F && event.hasControlDown()) {
            popup = null;
            list = null;
            setFocused(searchBox);
            return true;
        }
        if (searchBox.isFocused()) {
            return super.keyPressed(event);
        }
        if (AshfallQuestsClient.OPEN_QUEST_BOOK_KEY.matches(event)) {
            onClose();
            return true;
        }
        ItemStack item = list != null ? list.hoveredItem() : popup != null ? popup.hoveredItem() : ItemStack.EMPTY;
        if (!item.isEmpty() && (key == InputConstants.KEY_R || key == InputConstants.KEY_U)) {
            RecipeViewerBridge.showRecipes(item, key == InputConstants.KEY_U);
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            selectNext(event.hasShiftDown() ? -1 : 1);
            return true;
        }
        if (popup == null && list == null && chapter != null) {
            if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) {
                int index = key - InputConstants.KEY_1;
                if (index < chapters.size()) {
                    select(chapters.get(index));
                }
                return true;
            }
            switch (key) {
                case InputConstants.KEY_SPACE -> CAMERA.centerOn(chapter);
                case InputConstants.KEY_F -> CAMERA.fitChapter(chapter, mapWidth(), mapHeight());
                case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> zoom(1);
                case InputConstants.KEY_MINUS -> zoom(-1);
                default -> {
                    return super.keyPressed(event);
                }
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private void zoom(int steps) {
        CAMERA.zoomAtScreenPoint(steps, mapX() + mapWidth() / 2.0, TOP_BAR + mapHeight() / 2.0,
                mapX(), TOP_BAR, mapWidth(), mapHeight());
    }

    @Override
    public boolean isPauseScreen() {
        return AshfallQuestsClientState.book().settings().pauseGame();
    }
}
