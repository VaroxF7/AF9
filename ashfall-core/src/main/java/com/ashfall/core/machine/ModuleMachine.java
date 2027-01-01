package com.ashfall.core.machine;

import com.ashfall.core.common.AutoSync;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.feature.IMuiMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;

import brachy.modularui.api.widget.IWidget;
import brachy.modularui.factory.PosGuiData;
import brachy.modularui.screen.UISettings;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widget.ParentWidget;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** A multiblock controller that runs no recipes and says in a few lines of text what it does: a module of a bigger machine. */
public abstract class ModuleMachine extends MultiblockControllerMachine implements IMuiMachine, ITextPage {

    protected ModuleMachine(BlockEntityCreationInfo info) {
        super(info);
        AutoSync.attach(this);
    }

    @Override
    public final void formStructure(@NotNull String name) {
        super.formStructure(name);
        if (isFormed() && name.equals(DEFAULT_STRUCTURE)) onStructureFormed();
    }

    @Override
    public final void invalidateStructure(String name) {
        super.invalidateStructure(name);
        if (name.equals(DEFAULT_STRUCTURE)) onStructureInvalid();
    }

    /** The structure stands. */
    protected void onStructureFormed() {}

    /** The structure broke. */
    protected void onStructureInvalid() {}

    @Override
    public void buildMainUI(ParentWidget<?> mainWidget, PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        mainWidget.child(getMainTextPanel(syncManager).margin(4, 2));
    }

    @Override
    public List<IWidget> getWidgetsForDisplay(PanelSyncManager syncManager) {
        List<IWidget> widgets = super.getWidgetsForDisplay(syncManager);
        widgets.add(textWidget("text", syncManager));
        return widgets;
    }
}
