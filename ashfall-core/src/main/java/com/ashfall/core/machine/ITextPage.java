package com.ashfall.core.machine;

import com.ashfall.core.ui.ClickData;
import com.ashfall.core.ui.ComponentPanelWidget;
import com.ashfall.core.ui.UiHost;

import net.minecraft.network.chat.Component;

import brachy.modularui.value.sync.PanelSyncManager;

import java.util.List;

/** A machine that writes lines of text on its screen, with words in them that can be clicked. */
public interface ITextPage {

    /** What fits into GregTech's text panel. */
    int TEXT_WIDTH = 180;

    /** The lines (server side, asked every tick while the screen is open). */
    void addDisplayText(List<Component> textList);

    /** A click on a word made with {@link ComponentPanelWidget#withButton}, on both sides. */
    default void handleDisplayClick(String id, ClickData click) {}

    /** The lines as a widget for GregTech's text panel; it takes the height they need. */
    default UiHost textWidget(String name, PanelSyncManager syncManager) {
        ComponentPanelWidget text = new ComponentPanelWidget(0, 0, this::addDisplayText).setMaxWidthLimit(TEXT_WIDTH)
                .clickHandler(this::handleDisplayClick);
        return UiHost.of(name, text, syncManager).followHeight(TEXT_WIDTH);
    }
}
