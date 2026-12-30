package com.ashfall.quests.client;

import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.engine.QuestState;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.ChapterGroup;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestLink;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.network.ClaimRewardPayload;
import com.ashfall.quests.network.CompleteCheckmarkPayload;
import com.ashfall.quests.search.QuestFuzzySearch;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Primary Ashfall Quest Book UI built natively on Minecraft 26.4.1's
 * {@link GuiGraphicsExtractor} and {@link Screen#extractRenderState(GuiGraphicsExtractor)}.
 *
 * <p>Features:
 * <ul>
 *   <li>Collapsible Chapter-Group Sidebar with completion badges</li>
 *   <li>Smooth zoomable/pannable 2D quest graph canvas</li>
 *   <li>Fuzzy search bar ({@code Ctrl+F}) jumping across all chapters</li>
 *   <li>Quest detail inspector with task submission, reward claiming, pin-to-HUD, and JEI/EMI lookup ({@code R}/{@code U})</li>
 * </ul>
 */
public final class QuestBookScreen extends Screen {

    private static final int TOP_BAR_H = 26;
    private static final int SIDEBAR_W = 162;
    private static final int INSPECTOR_W = 216;

    private final QuestGraphCamera camera = new QuestGraphCamera();
    private boolean sidebarOpen = true;
    private boolean draggingCanvas = false;
    private int sidebarScroll = 0;

    @Nullable
    private ChapterDefinition activeChapter;
    @Nullable
    private QuestDefinition selectedQuest;
    @Nullable
    private QuestDefinition hoveredQuest;
    @Nullable
    private ItemStack hoveredRecipeStack;

    private EditBox searchBox;
    private List<QuestFuzzySearch.SearchResult> searchResults = List.of();
    private final List<ClickableRow> clickableRows = new ArrayList<>();

    private record ClickableRow(int x, int y, int w, int h, Runnable onClick, @Nullable ItemStack recipeStack) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public QuestBookScreen() {
        super(Component.translatable("screen.ashfall_quests.book.title"));
    }

    @Override
    protected void init() {
        super.init();
        QuestBook book = AshfallQuestsClientState.book();
        if (activeChapter == null && !book.chapters().isEmpty()) {
            activeChapter = book.chapters().getFirst();
            camera.fitChapter(activeChapter, canvasWidth(), canvasHeight());
        }

        int searchW = Math.min(220, Math.max(120, this.width / 3));
        searchBox = new EditBox(this.font, (this.width - searchW) / 2, 4, searchW, 18,
                Component.translatable("screen.ashfall_quests.search"));
        searchBox.setHint(Component.literal("Search quests... (Ctrl+F)"));
        searchBox.setResponder(this::onSearchChanged);
        addRenderableWidget(searchBox);
    }

    private void onSearchChanged(String query) {
        if (query == null || query.isBlank()) {
            searchResults = List.of();
        } else {
            searchResults = QuestFuzzySearch.search(
                    AshfallQuestsClientState.book(), query, AshfallQuestsClientState::resolveText, 10);
        }
    }

    private int canvasX() {
        return sidebarOpen ? SIDEBAR_W : 0;
    }

    private int canvasY() {
        return TOP_BAR_H;
    }

    private int canvasWidth() {
        int right = selectedQuest != null ? INSPECTOR_W : 0;
        return Math.max(80, this.width - canvasX() - right);
    }

    private int canvasHeight() {
        return Math.max(80, this.height - TOP_BAR_H);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui) {
        camera.step(gui.partialTicks());
        clickableRows.clear();
        hoveredQuest = null;
        hoveredRecipeStack = null;

        int mx = gui.mouseX();
        int my = gui.mouseY();

        // Dark slate obsidian backdrop
        gui.fill(0, 0, this.width, this.height, 0xF011141B);

        // 1. 2D Quest Graph Canvas
        renderCanvas(gui, mx, my);

        // 2. Sidebar
        if (sidebarOpen) {
            renderSidebar(gui, mx, my);
        }

        // 3. Quest Inspector Drawer
        if (selectedQuest != null) {
            renderInspector(gui, selectedQuest, mx, my);
        }

        // 4. Top Bar & Search Dropdown
        renderTopBar(gui, mx, my);
        super.extractRenderState(gui);
        if (!searchResults.isEmpty()) {
            renderSearchDropdown(gui, mx, my);
        }

        // 5. Hover Tooltip on Canvas Quest
        if (hoveredQuest != null && searchResults.isEmpty()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(AshfallQuestsClientState.resolveText(hoveredQuest.displayTitle())));
            if (hoveredQuest.subtitle() != null && !hoveredQuest.subtitle().isBlank()) {
                tip.add(Component.literal(AshfallQuestsClientState.resolveText(hoveredQuest.subtitle())));
            }
            QuestState st = AshfallQuestsClientState.graph().evaluateState(hoveredQuest, AshfallQuestsClientState.progress());
            tip.add(Component.literal("Status: " + st.name()));
            gui.setComponentTooltipForNextFrame(this.font, tip, mx, my);
        }
    }

    private void renderTopBar(GuiGraphicsExtractor gui, int mx, int my) {
        gui.fill(0, 0, this.width, TOP_BAR_H, 0xFF1A1F2B);
        gui.horizontalLine(0, this.width, TOP_BAR_H - 1, 0xFF31394D);

        // Sidebar toggle button
        int bx = 6;
        int by = 4;
        int bw = 20;
        int bh = 18;
        boolean hov = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        gui.fill(bx, by, bx + bw, by + bh, hov ? 0xFF354059 : 0xFF252C3D);
        gui.centeredText(this.font, sidebarOpen ? "<" : ">", bx + bw / 2, by + 5, 0xFFEAECEF);
        clickableRows.add(new ClickableRow(bx, by, bw, bh, () -> sidebarOpen = !sidebarOpen, null));

        // Title
        String bookTitle = activeChapter != null
                ? AshfallQuestsClientState.resolveText(activeChapter.title())
                : AshfallQuestsClientState.book().title();
        gui.text(this.font, this.font.plainSubstrByWidth(bookTitle, 140), 32, 9, 0xFFF5B731, false);

        // Claim All button on top-right
        int claimW = 72;
        int claimX = this.width - claimW - 6;
        boolean claimHov = mx >= claimX && mx < claimX + claimW && my >= 4 && my < 22;
        gui.fill(claimX, 4, claimX + claimW, 22, claimHov ? 0xFF2E7D4A : 0xFF215A36);
        gui.outline(claimX, 4, claimW, 18, 0xFF47C971);
        gui.centeredText(this.font, "Claim All", claimX + claimW / 2, 9, 0xFFFFFFFF);
        clickableRows.add(new ClickableRow(claimX, 4, claimW, 18,
                () -> ClientPacketDistributor.sendToServer(new ClaimRewardPayload("", true)), null));
    }

    private void renderSidebar(GuiGraphicsExtractor gui, int mx, int my) {
        int x0 = 0;
        int y0 = TOP_BAR_H;
        int h = this.height - TOP_BAR_H;
        gui.fill(x0, y0, SIDEBAR_W, this.height, 0xEE161A24);
        gui.verticalLine(SIDEBAR_W - 1, y0, this.height, 0xFF2D3548);

        QuestBook book = AshfallQuestsClientState.book();
        TeamQuestProgress prog = AshfallQuestsClientState.progress();

        // Group chapters by ChapterGroup
        Map<String, List<ChapterDefinition>> grouped = new LinkedHashMap<>();
        for (ChapterGroup g : book.chapterGroups()) {
            grouped.put(g.id(), new ArrayList<>());
        }
        for (ChapterDefinition ch : book.chapters()) {
            grouped.computeIfAbsent(ch.groupId(), k -> new ArrayList<>()).add(ch);
        }

        gui.enableScissor(0, y0, SIDEBAR_W - 1, this.height);
        int cy = y0 + 6 - sidebarScroll;
        for (Map.Entry<String, List<ChapterDefinition>> entry : grouped.entrySet()) {
            List<ChapterDefinition> list = entry.getValue();
            if (list.isEmpty()) {
                continue;
            }
            String groupTitle = book.chapterGroups().stream()
                    .filter(g -> g.id().equals(entry.getKey()))
                    .map(ChapterGroup::title)
                    .findFirst()
                    .orElse("Chapters");
            gui.text(this.font, groupTitle.toUpperCase(), 8, cy, 0xFF7D8A9E, false);
            cy += 13;

            for (ChapterDefinition ch : list) {
                int rowH = 20;
                boolean isSel = activeChapter != null && activeChapter.id().equals(ch.id());
                boolean isHov = mx >= 2 && mx < SIDEBAR_W - 2 && my >= Math.max(y0, cy) && my < cy + rowH;
                if (isSel) {
                    gui.fill(2, cy, SIDEBAR_W - 3, cy + rowH, 0xFF2A344B);
                    gui.fill(2, cy, 4, cy + rowH, 0xFFF5B731);
                } else if (isHov) {
                    gui.fill(2, cy, SIDEBAR_W - 3, cy + rowH, 0xFF202636);
                }

                ItemStack icon = QuestToast.resolveIconStack(ch.icon());
                gui.fakeItem(icon, 6, cy + 2);

                int done = 0;
                for (QuestDefinition q : ch.quests()) {
                    if (prog.isQuestCompleted(q.id())) {
                        done++;
                    }
                }
                int pct = ch.quests().isEmpty() ? 100 : (done * 100) / ch.quests().size();
                String badge = pct + "%";
                int badgeW = this.font.width(badge);
                String name = AshfallQuestsClientState.resolveText(ch.title());
                gui.text(this.font, this.font.plainSubstrByWidth(name, SIDEBAR_W - 34 - badgeW),
                        25, cy + 6, isSel ? 0xFFFFFFFF : 0xFFC8D0DE, false);
                gui.text(this.font, badge, SIDEBAR_W - badgeW - 6, cy + 6,
                        pct == 100 ? 0xFF47C971 : 0xFF8A96AD, false);

                ChapterDefinition targetChapter = ch;
                clickableRows.add(new ClickableRow(2, cy, SIDEBAR_W - 5, rowH, () -> {
                    activeChapter = targetChapter;
                    selectedQuest = null;
                    camera.fitChapter(targetChapter, canvasWidth(), canvasHeight());
                }, null));
                cy += rowH + 1;
            }
            cy += 6;
        }
        gui.disableScissor();
    }

    private void renderCanvas(GuiGraphicsExtractor gui, int mx, int my) {
        int vx = canvasX();
        int vy = canvasY();
        int vw = canvasWidth();
        int vh = canvasHeight();

        gui.enableScissor(vx, vy, vx + vw, vy + vh);
        gui.fill(vx, vy, vx + vw, vy + vh, 0xFF0E1117);

        ChapterDefinition ch = activeChapter;
        if (ch == null) {
            gui.centeredText(this.font, "No quest chapters loaded in config/ashfall_quests/",
                    vx + vw / 2, vy + vh / 2, 0xFF8892A4);
            gui.disableScissor();
            return;
        }

        QuestBook book = AshfallQuestsClientState.book();
        DependencyGraph graph = AshfallQuestsClientState.graph();
        TeamQuestProgress prog = AshfallQuestsClientState.progress();

        // Map local quest coordinates for dependency line drawing
        Map<String, double[]> nodePos = new LinkedHashMap<>();
        for (QuestDefinition q : ch.quests()) {
            nodePos.put(q.id(), new double[]{q.x(), q.y()});
            for (QuestTask t : q.tasks()) {
                nodePos.put(t.id(), new double[]{q.x(), q.y()});
            }
        }
        for (QuestLink l : ch.questLinks()) {
            nodePos.put(l.id(), new double[]{l.x(), l.y()});
            nodePos.putIfAbsent(l.linkedQuestId(), new double[]{l.x(), l.y()});
        }

        // Draw dependency lines first
        if (!ch.defaultHideDependencyLines()) {
            for (QuestDefinition q : ch.quests()) {
                if (q.hideDependencyLines() || !graph.isVisible(q, prog)) {
                    continue;
                }
                int x2 = (int) Math.round(camera.worldToScreenX(q.x(), vx, vw));
                int y2 = (int) Math.round(camera.worldToScreenY(q.y(), vy, vh));
                for (String depId : q.dependencies()) {
                    double[] p1 = nodePos.get(depId);
                    if (p1 == null) {
                        continue;
                    }
                    int x1 = (int) Math.round(camera.worldToScreenX(p1[0], vx, vw));
                    int y1 = (int) Math.round(camera.worldToScreenY(p1[1], vy, vh));
                    boolean satisfied = graph.isDependencySatisfied(depId, prog);
                    int lineColor = satisfied ? 0xCC47C971 : 0x774C566A;
                    drawLine(gui, x1, y1, x2, y2, lineColor);
                }
            }
        }

        // Draw quest link nodes
        for (QuestLink link : ch.questLinks()) {
            QuestDefinition target = book.quest(link.linkedQuestId());
            if (target == null) {
                continue;
            }
            int sx = (int) Math.round(camera.worldToScreenX(link.x(), vx, vw));
            int sy = (int) Math.round(camera.worldToScreenY(link.y(), vy, vh));
            int half = Math.max(8, (int) Math.round(12 * camera.zoom()));
            gui.fill(sx - half, sy - half, sx + half, sy + half, 0xCC1E2636);
            gui.outline(sx - half, sy - half, half * 2, half * 2, 0xFF64B5F6);
            gui.fakeItem(QuestToast.resolveIconStack(target.effectiveIcon()), sx - 8, sy - 8);
        }

        // Draw quest nodes
        for (QuestDefinition q : ch.quests()) {
            if (!graph.isVisible(q, prog)) {
                continue;
            }
            int sx = (int) Math.round(camera.worldToScreenX(q.x(), vx, vw));
            int sy = (int) Math.round(camera.worldToScreenY(q.y(), vy, vh));
            int radius = Math.max(9, (int) Math.round(13 * q.size() * camera.zoom()));
            if (sx + radius < vx || sx - radius > vx + vw || sy + radius < vy || sy - radius > vy + vh) {
                continue;
            }

            QuestState state = graph.evaluateState(q, prog);
            boolean isSelected = selectedQuest != null && selectedQuest.id().equals(q.id());
            boolean isHov = mx >= vx && mx < vx + vw && my >= vy && my < vy + vh
                    && mx >= sx - radius && mx <= sx + radius && my >= sy - radius && my <= sy + radius;
            if (isHov) {
                hoveredQuest = q;
            }

            int fillColor = switch (state) {
                case COMPLETED -> 0xDD1A472A;
                case IN_PROGRESS -> 0xDD3D3212;
                case AVAILABLE -> 0xDD1F2A3E;
                case LOCKED -> 0xCC161820;
            };
            int borderColor = isSelected ? 0xFFFFFFFF : switch (state) {
                case COMPLETED -> 0xFF47C971;
                case IN_PROGRESS -> 0xFFF5B731;
                case AVAILABLE -> 0xFF5DA9FF;
                case LOCKED -> 0xFF3E4556;
            };

            drawQuestNodeShape(gui, sx, sy, radius, q.effectiveShape(ch.defaultQuestShape()), fillColor, borderColor);
            gui.fakeItem(QuestToast.resolveIconStack(q.effectiveIcon()), sx - 8, sy - 8);

            // Unclaimed reward dot indicator
            if (state == QuestState.COMPLETED && hasUnclaimedReward(q)) {
                gui.fill(sx + radius - 5, sy - radius + 1, sx + radius - 1, sy - radius + 5, 0xFFFFD54F);
            }
        }

        gui.disableScissor();
    }

    private void drawQuestNodeShape(GuiGraphicsExtractor gui, int cx, int cy, int r, String shape, int fill, int border) {
        if ("none".equals(shape)) {
            return;
        }
        // Clean geometric node frame; octagonal/circular/diamond chamfer approximation using horizontal spans
        if ("circle".equals(shape) || "hexagon".equals(shape) || "octagon".equals(shape) || "gear".equals(shape)) {
            int cut = Math.max(2, r / 3);
            gui.fill(cx - r + cut, cy - r, cx + r - cut, cy + r, fill);
            gui.fill(cx - r, cy - r + cut, cx + r, cy + r - cut, fill);
            gui.horizontalLine(cx - r + cut, cx + r - cut, cy - r, border);
            gui.horizontalLine(cx - r + cut, cx + r - cut, cy + r - 1, border);
            gui.verticalLine(cx - r, cy - r + cut, cy + r - cut, border);
            gui.verticalLine(cx + r - 1, cy - r + cut, cy + r - cut, border);
        } else {
            gui.fill(cx - r, cy - r, cx + r, cy + r, fill);
            gui.outline(cx - r, cy - r, r * 2, r * 2, border);
        }
    }

    private void drawLine(GuiGraphicsExtractor gui, int x1, int y1, int x2, int y2, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (steps <= 0) {
            return;
        }
        int stride = Math.max(1, steps / 64);
        for (int i = 0; i <= steps; i += stride) {
            int px = x1 + (x2 - x1) * i / steps;
            int py = y1 + (y2 - y1) * i / steps;
            gui.fill(px, py, px + 2, py + 2, color);
        }
    }

    private void renderInspector(GuiGraphicsExtractor gui, QuestDefinition q, int mx, int my) {
        int x0 = this.width - INSPECTOR_W;
        int y0 = TOP_BAR_H;
        gui.fill(x0, y0, this.width, this.height, 0xF2171B26);
        gui.verticalLine(x0, y0, this.height, 0xFF2D3548);

        TeamQuestProgress prog = AshfallQuestsClientState.progress();
        int pad = 8;
        int y = y0 + pad;

        // Header + Pin & Close buttons
        String title = AshfallQuestsClientState.resolveText(q.displayTitle());
        gui.text(this.font, this.font.plainSubstrByWidth(title, INSPECTOR_W - 64), x0 + pad, y + 3, 0xFFF5B731, false);

        boolean pinned = AshfallQuestsClientState.isPinned(q.id());
        int pinX = this.width - 50;
        gui.fill(pinX, y, pinX + 26, y + 14, pinned ? 0xFF2E7D4A : 0xFF2A3245);
        gui.centeredText(this.font, pinned ? "Unp" : "Pin", pinX + 13, y + 3, 0xFFFFFFFF);
        clickableRows.add(new ClickableRow(pinX, y, 26, 14, () -> AshfallQuestsClientState.togglePin(q.id()), null));

        int closeX = this.width - 20;
        gui.fill(closeX, y, closeX + 14, y + 14, 0xFF4A252B);
        gui.centeredText(this.font, "x", closeX + 7, y + 3, 0xFFFFFFFF);
        clickableRows.add(new ClickableRow(closeX, y, 14, 14, () -> selectedQuest = null, null));

        y += 20;
        if (q.subtitle() != null && !q.subtitle().isBlank()) {
            String sub = AshfallQuestsClientState.resolveText(q.subtitle());
            gui.text(this.font, this.font.plainSubstrByWidth(sub, INSPECTOR_W - pad * 2), x0 + pad, y, 0xFFAAB4C4, false);
            y += 12;
        }

        // Tasks Section
        gui.horizontalLine(x0 + pad, this.width - pad, y, 0xFF2D3548);
        y += 5;
        gui.text(this.font, "TASKS", x0 + pad, y, 0xFF7D8A9E, false);
        y += 12;

        for (QuestTask task : q.tasks()) {
            if (y > this.height - 90) {
                break;
            }
            long cur = prog.getTaskProgress(task.id());
            long max = task.maxProgress();
            boolean done = cur >= max;
            int rowH = 20;
            boolean hov = mx >= x0 + pad && mx < this.width - pad && my >= y && my < y + rowH;
            gui.fill(x0 + pad, y, this.width - pad, y + rowH, hov ? 0xFF263044 : 0xFF1D2332);

            ItemStack itemStack = resolveTaskItemStack(task);
            if (!itemStack.isEmpty()) {
                gui.fakeItem(itemStack, x0 + pad + 2, y + 2);
                if (hov) {
                    hoveredRecipeStack = itemStack;
                }
            }
            String label = task.title() != null && !task.title().isBlank()
                    ? AshfallQuestsClientState.resolveText(task.title())
                    : switch (task) {
                        case QuestTask.ItemTask it -> it.matcher().primaryItemId() != null ? it.matcher().primaryItemId() : it.matcher().kind();
                        case QuestTask.FluidTask ft -> ft.fluidId() + " (" + ft.amount() + "mB)";
                        case QuestTask.CheckmarkTask ignored -> "Click to Check";
                        case QuestTask.AdvancementTask at -> at.advancementId();
                        case QuestTask.DimensionTask dt -> dt.dimensionId();
                        case QuestTask.CustomTask ct -> "Custom: " + ct.customKey();
                    };
            String status = cur + "/" + max;
            int sw = this.font.width(status);
            int textX = itemStack.isEmpty() ? x0 + pad + 4 : x0 + pad + 22;
            gui.text(this.font, this.font.plainSubstrByWidth(label, INSPECTOR_W - (textX - x0) - sw - 14),
                    textX, y + 6, done ? 0xFF7BE89A : 0xFFE5EAF2, false);
            gui.text(this.font, status, this.width - pad - sw - 4, y + 6, done ? 0xFF7BE89A : 0xFFF5B731, false);

            Runnable clickAction = task instanceof QuestTask.CheckmarkTask && !done
                    ? () -> ClientPacketDistributor.sendToServer(new CompleteCheckmarkPayload(task.id()))
                    : () -> {
                        if (!itemStack.isEmpty()) {
                            RecipeViewerBridge.showRecipes(itemStack, false);
                        }
                    };
            clickableRows.add(new ClickableRow(x0 + pad, y, INSPECTOR_W - pad * 2, rowH, clickAction,
                    itemStack.isEmpty() ? null : itemStack));
            y += rowH + 3;
        }

        // Rewards Section
        if (!q.rewards().isEmpty()) {
            y += 4;
            gui.horizontalLine(x0 + pad, this.width - pad, y, 0xFF2D3548);
            y += 5;
            gui.text(this.font, "REWARDS", x0 + pad, y, 0xFF7D8A9E, false);
            y += 12;

            boolean completed = prog.isQuestCompleted(q.id());
            for (QuestReward reward : q.rewards()) {
                if (y > this.height - 26) {
                    break;
                }
                boolean claimed = AshfallQuestsClientState.isRewardClaimedLocally(reward.id());
                int rowH = 18;
                boolean hov = mx >= x0 + pad && mx < this.width - pad && my >= y && my < y + rowH;
                int bg = claimed ? 0xFF18221D : (completed ? (hov ? 0xFF2A5B3E : 0xFF1E422E) : 0xFF1D2332);
                gui.fill(x0 + pad, y, this.width - pad, y + rowH, bg);

                String label = switch (reward) {
                    case QuestReward.ItemReward ir -> ir.count() + "x " + ir.itemId();
                    case QuestReward.XpReward xr -> (xr.xpLevels() > 0 ? xr.xpLevels() + " Lvl " : "") + (xr.xp() > 0 ? xr.xp() + " XP" : "");
                    case QuestReward.LootReward lr -> "Loot Table #" + lr.tableId().substring(0, Math.min(6, lr.tableId().length()));
                    case QuestReward.RandomReward rr -> "Random Reward";
                };
                String badge = claimed ? "Claimed" : (completed ? "Claim" : "Locked");
                int bw = this.font.width(badge);
                gui.text(this.font, this.font.plainSubstrByWidth(label, INSPECTOR_W - pad * 2 - bw - 12),
                        x0 + pad + 4, y + 5, 0xFFE5EAF2, false);
                gui.text(this.font, badge, this.width - pad - bw - 4, y + 5,
                        claimed ? 0xFF6B8A76 : (completed ? 0xFF47C971 : 0xFF6E778A), false);

                ItemStack rewStack = resolveRewardItemStack(reward);
                if (hov && !rewStack.isEmpty()) {
                    hoveredRecipeStack = rewStack;
                }
                if (completed && !claimed) {
                    String rid = reward.id();
                    clickableRows.add(new ClickableRow(x0 + pad, y, INSPECTOR_W - pad * 2, rowH,
                            () -> ClientPacketDistributor.sendToServer(new ClaimRewardPayload(rid, false)),
                            rewStack.isEmpty() ? null : rewStack));
                }
                y += rowH + 3;
            }
        }
    }

    private void renderSearchDropdown(GuiGraphicsExtractor gui, int mx, int my) {
        int x = searchBox.getX();
        int y = searchBox.getY() + searchBox.getHeight() + 2;
        int w = searchBox.getWidth();
        int rowH = 18;
        int totalH = searchResults.size() * rowH + 4;
        gui.fill(x, y, x + w, y + totalH, 0xF51A202E);
        gui.outline(x, y, w, totalH, 0xFFF5B731);

        int cy = y + 2;
        for (QuestFuzzySearch.SearchResult res : searchResults) {
            boolean hov = mx >= x && mx < x + w && my >= cy && my < cy + rowH;
            if (hov) {
                gui.fill(x + 1, cy, x + w - 1, cy + rowH, 0xFF2B364F);
            }
            String qName = AshfallQuestsClientState.resolveText(res.quest().displayTitle());
            String cName = AshfallQuestsClientState.resolveText(res.chapter().title());
            gui.text(this.font, this.font.plainSubstrByWidth(qName, w - 70), x + 5, cy + 5, 0xFFFFFFFF, false);
            String clippedCh = this.font.plainSubstrByWidth(cName, 60);
            gui.text(this.font, clippedCh, x + w - this.font.width(clippedCh) - 5, cy + 5, 0xFF8A96AD, false);

            clickableRows.add(new ClickableRow(x, cy, w, rowH, () -> {
                activeChapter = res.chapter();
                selectedQuest = res.quest();
                camera.focusOn(res.quest().x(), res.quest().y(), 1.25);
                searchBox.setValue("");
                searchResults = List.of();
            }, null));
            cy += rowH;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        double mx = event.x();
        double my = event.y();

        // Check clickable overlays/buttons in reverse draw order (topmost first)
        for (int i = clickableRows.size() - 1; i >= 0; i--) {
            ClickableRow row = clickableRows.get(i);
            if (row.contains(mx, my)) {
                row.onClick().run();
                return true;
            }
        }

        // Canvas click: select hovered quest or start pan drag
        if (mx >= canvasX() && mx < canvasX() + canvasWidth() && my >= canvasY()) {
            if (hoveredQuest != null && event.isLeftMouse()) {
                selectedQuest = hoveredQuest;
                return true;
            }
            if (event.isLeftMouse() || event.isMiddleMouse()) {
                draggingCanvas = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingCanvas = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingCanvas) {
            camera.panByScreenPixels(dragX, dragY);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (sidebarOpen && mouseX < SIDEBAR_W && mouseY >= TOP_BAR_H) {
            sidebarScroll = Math.max(0, sidebarScroll - (int) (scrollY * 18));
            return true;
        }
        if (mouseX >= canvasX() && mouseX < canvasX() + canvasWidth() && mouseY >= canvasY()) {
            camera.zoomAtScreenPoint(scrollY, mouseX, mouseY, canvasX(), canvasY(), canvasWidth(), canvasHeight());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Ctrl+F focuses fuzzy search bar
        if (event.key() == InputConstants.KEY_F && (event.modifiers() & 2) != 0) {
            setFocused(searchBox);
            return true;
        }
        // R / U invokes optional JEI/EMI lookup on hovered task/reward item
        if (!searchBox.isFocused() && hoveredRecipeStack != null && !hoveredRecipeStack.isEmpty()) {
            if (event.key() == InputConstants.KEY_R) {
                RecipeViewerBridge.showRecipes(hoveredRecipeStack, false);
                return true;
            }
            if (event.key() == InputConstants.KEY_U) {
                RecipeViewerBridge.showRecipes(hoveredRecipeStack, true);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return super.charTyped(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private boolean hasUnclaimedReward(QuestDefinition q) {
        for (QuestReward r : q.rewards()) {
            if (!AshfallQuestsClientState.isRewardClaimedLocally(r.id())) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack resolveTaskItemStack(QuestTask task) {
        if (task instanceof QuestTask.ItemTask it) {
            String primary = it.matcher().primaryItemId();
            if (primary != null) {
                Identifier id = Identifier.tryParse(primary);
                if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                    return new ItemStack(BuiltInRegistries.ITEM.getValue(id));
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack resolveRewardItemStack(QuestReward reward) {
        if (reward instanceof QuestReward.ItemReward ir) {
            Identifier id = Identifier.tryParse(ir.itemId());
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                return new ItemStack(BuiltInRegistries.ITEM.getValue(id), Math.max(1, ir.count()));
            }
        }
        return ItemStack.EMPTY;
    }
}
