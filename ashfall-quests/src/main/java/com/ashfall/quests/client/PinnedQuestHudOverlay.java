package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestTask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.gui.HudLayer;

import java.util.Set;

/**
 * Minecraft 26.4.1 {@link HudLayer} rendering pinned quests and live task progress bars
 * using {@link GuiGraphicsExtractor}.
 */
public final class PinnedQuestHudOverlay implements HudLayer {

    public static final Identifier LAYER_ID =
            Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "pinned_quests_hud");

    @Override
    public void render(GuiGraphicsExtractor gui) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() instanceof QuestBookScreen) {
            return;
        }
        Set<String> pinned = AshfallQuestsClientState.pinnedQuestIds();
        if (pinned.isEmpty()) {
            return;
        }

        QuestBook book = AshfallQuestsClientState.book();
        TeamQuestProgress progress = AshfallQuestsClientState.progress();
        Font font = mc.font;

        int panelW = 186;
        int x = gui.guiWidth() - panelW - 8;
        int y = 10;

        for (String questId : pinned) {
            QuestDefinition quest = book.quest(questId);
            if (quest == null) {
                continue;
            }
            int taskLines = Math.min(4, quest.tasks().size());
            int cardH = 20 + taskLines * 12;

            gui.fill(x, y, x + panelW, y + cardH, 0xBB14171F);
            boolean completed = progress.isQuestCompleted(quest.id());
            int accent = completed ? 0xFF47C971 : 0xFFD99B26;
            gui.fill(x, y, x + 2, y + cardH, accent);
            gui.outline(x, y, panelW, cardH, 0x66FFFFFF);

            String title = AshfallQuestsClientState.resolveText(quest.displayTitle());
            gui.text(font, font.plainSubstrByWidth(title, panelW - 14), x + 7, y + 5,
                    completed ? 0xFF8EF5A8 : 0xFFF5F7FA, true);

            int ty = y + 18;
            int shown = 0;
            for (QuestTask task : quest.tasks()) {
                if (shown >= taskLines) {
                    break;
                }
                long cur = progress.getTaskProgress(task.id());
                long max = task.maxProgress();
                boolean done = cur >= max;
                String label = taskLabel(task);
                String counter = cur + "/" + max;
                int counterW = font.width(counter);
                String clipped = font.plainSubstrByWidth(label, panelW - counterW - 18);

                gui.text(font, clipped, x + 7, ty, done ? 0xFF7BE89A : 0xFFCBD2DE, false);
                gui.text(font, counter, x + panelW - counterW - 6, ty, done ? 0xFF7BE89A : 0xFFF2C94C, false);

                // Mini progress bar under task line
                int barW = panelW - 14;
                int fillW = max > 0 ? (int) ((barW * Math.min(cur, max)) / max) : 0;
                gui.fill(x + 7, ty + 9, x + 7 + barW, ty + 11, 0x55FFFFFF);
                if (fillW > 0) {
                    gui.fill(x + 7, ty + 9, x + 7 + fillW, ty + 11, done ? 0xFF47C971 : 0xFF4DA3FF);
                }

                ty += 12;
                shown++;
            }
            y += cardH + 6;
        }
    }

    private static String taskLabel(QuestTask task) {
        if (task.title() != null && !task.title().isBlank()) {
            return AshfallQuestsClientState.resolveText(task.title());
        }
        return switch (task) {
            case QuestTask.ItemTask it -> it.matcher().primaryItemId() != null ? it.matcher().primaryItemId() : it.matcher().kind();
            case QuestTask.FluidTask ft -> ft.fluidId();
            case QuestTask.CheckmarkTask ignored -> "Checkmark";
            case QuestTask.AdvancementTask at -> at.advancementId();
            case QuestTask.DimensionTask dt -> "Visit " + dt.dimensionId();
            case QuestTask.CustomTask ct -> ct.customKey();
        };
    }
}
