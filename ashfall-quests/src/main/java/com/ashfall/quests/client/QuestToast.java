package com.ashfall.quests.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Notification for a completed task, quest or chapter and for a reward.
 */
public final class QuestToast implements Toast {

    private static final long DISPLAY_DURATION_MS = 4500L;

    private final Component header;
    private final Component text;
    private final List<Picture> icons;
    private Toast.Visibility wantedVisibility = Toast.Visibility.SHOW;

    QuestToast(Component header, Component text, List<Picture> icons) {
        this.header = header;
        this.text = text;
        this.icons = icons;
    }

    @Override
    public Toast.Visibility getWantedVisibility() {
        return wantedVisibility;
    }

    @Override
    public void update(ToastManager manager, long timeSinceLastVisible) {
        double mult = manager.getNotificationDisplayTimeMultiplier();
        this.wantedVisibility = timeSinceLastVisible >= (long) (DISPLAY_DURATION_MS * mult)
                ? Toast.Visibility.HIDE
                : Toast.Visibility.SHOW;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui, Font font, long timeSinceLastVisible) {
        int w = width();
        int h = height();
        gui.fill(0, 0, w, h, 0xEE181A20);
        gui.outline(0, 0, w, h, 0xFFD99B26);
        gui.fill(0, 0, 3, h, 0xFFF5B731);

        QuestLabels.current(icons).draw(gui, 8, (h - 16) / 2.0, 16);
        gui.text(font, header, 30, 6, 0xFFF5B731, false);
        gui.text(font, QuestBookScreen.fit(font, text, w - 36), 30, 18, 0xFFF0F2F5, false);
    }
}
