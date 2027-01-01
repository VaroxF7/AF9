package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.machine.feature.IMuiMachine;

import com.ashfall.core.ui.UiHost;
import com.ashfall.core.ui.Widget;

import brachy.modularui.factory.PosGuiData;
import brachy.modularui.screen.UISettings;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widget.ParentWidget;

/** A single block or a hatch whose screen is a page of Ashfall's own widgets above the player inventory. */
public interface WidgetPage extends IMuiMachine {

    /** The page; made on both sides. */
    Widget createUIWidget();

    @Override
    default void buildMainUI(ParentWidget<?> mainWidget, PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        mainWidget.child(UiHost.of("page", createUIWidget(), syncManager));
    }
}
