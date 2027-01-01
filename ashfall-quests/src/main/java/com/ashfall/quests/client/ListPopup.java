package com.ashfall.quests.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A list to pick one entry from, shown above everything else: the rewards of a choice, the items that a task
 * accepts, or the quests before and after a quest.
 */
final class ListPopup {

    private static final int ROW_HEIGHT = 20;
    private static final int WIDTH = 200;

    record Row(Picture icon, Component text, Runnable onClick) {
    }

    private final Component title;
    private final List<Row> rows;
    private int scroll;
    private int x;
    private int y;
    private int height;
    @Nullable
    private Row hovered;

    ListPopup(Component title, List<Row> rows) {
        this.title = title;
        this.rows = rows;
    }

    void draw(GuiGraphicsExtractor gui, Font font, int screenWidth, int screenHeight, int mouseX, int mouseY) {
        height = Math.min(screenHeight - 40, 24 + rows.size() * ROW_HEIGHT);
        x = (screenWidth - WIDTH) / 2;
        y = (screenHeight - height) / 2;
        scroll = Math.clamp(scroll, 0, Math.max(0, 24 + rows.size() * ROW_HEIGHT - height));
        hovered = null;

        gui.fill(0, 0, screenWidth, screenHeight, 0x90000000);
        gui.fill(x, y, x + WIDTH, y + height, 0xFF1B202C);
        gui.outline(x, y, WIDTH, height, 0xFF59637A);
        gui.centeredText(font, QuestBookScreen.fit(font, title, WIDTH - 12), x + WIDTH / 2, y + 7, 0xFFF5B731);

        int top = y + 21;
        int bottom = y + height - 2;
        gui.enableScissor(x + 1, top, x + WIDTH - 1, bottom);
        int rowY = top - scroll;
        for (Row row : rows) {
            if (rowY + ROW_HEIGHT > top && rowY < bottom) {
                boolean hover = mouseX > x && mouseX < x + WIDTH && mouseY >= Math.max(top, rowY)
                        && mouseY < Math.min(bottom, rowY + ROW_HEIGHT);
                if (hover) {
                    hovered = row;
                    gui.fill(x + 2, rowY, x + WIDTH - 2, rowY + ROW_HEIGHT, 0xFF2E3850);
                }
                row.icon().draw(gui, x + 6, rowY + 2, 16);
                gui.text(font, QuestBookScreen.fit(font, row.text(), WIDTH - 34), x + 27, rowY + 6, 0xFFE5EAF2, false);
            }
            rowY += ROW_HEIGHT;
        }
        gui.disableScissor();
        if (hovered != null && !hovered.icon().item().isEmpty()) {
            gui.setTooltipForNextFrame(font, hovered.icon().item(), mouseX, mouseY);
        }
    }

    ItemStack hoveredItem() {
        return hovered == null ? ItemStack.EMPTY : hovered.icon().item();
    }

    /** Returns true if the click was outside of the list, which closes it. */
    boolean click(double mouseX, double mouseY) {
        if (hovered != null) {
            hovered.onClick().run();
            return false;
        }
        return mouseX < x || mouseX >= x + WIDTH || mouseY < y || mouseY >= y + height;
    }

    void scroll(double amount) {
        scroll -= (int) (amount * ROW_HEIGHT);
    }
}
