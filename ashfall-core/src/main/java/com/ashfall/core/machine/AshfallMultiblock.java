package com.ashfall.core.machine;

import net.minecraft.server.level.ServerLevel;
import com.gregtechceu.gtceu.api.multiblock.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.multiblock.pattern.PatternState;
import com.gregtechceu.gtceu.api.multiblock.error.PatternError;
import brachy.modularui.widgets.layout.Flow;
import com.ashfall.core.common.AutoSync;
import com.ashfall.core.machine.console.SidePanelsPage;
import com.ashfall.core.ui.ClickData;
import com.ashfall.core.ui.UiHost;
import com.ashfall.core.ui.Widget;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;

import net.minecraft.network.chat.Component;

import com.gregtechceu.gtceu.api.machine.mui.MachineUIPanelBuilder;
import brachy.modularui.widgets.SlotGroupWidget;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.factory.PosGuiData;
import brachy.modularui.screen.UISettings;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widget.ParentWidget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * An Ashfall multiblock that runs GregTech recipes. Adds to GregTech's: {@link #onStructureFormed} and
 * {@link #onStructureInvalid} for the whole structure, lines of text below GregTech's own ({@link #addDisplayText}), and a
 * page of Ashfall's own widgets instead of the text panel ({@link #createUIWidget}).
 */
public class AshfallMultiblock extends WorkableElectricMultiblockMachine implements ITextPage {

    private boolean forming;

    public AshfallMultiblock(BlockEntityCreationInfo info) {
        super(info);
        AutoSync.attach(this);
    }

    public AshfallMultiblock(BlockEntityCreationInfo info, RecipeLogic recipeLogic) {
        super(info, recipeLogic);
        AutoSync.attach(this);
    }

    @Override
    public final void formStructure(@NotNull String name) {
        if (name.equals(DEFAULT_STRUCTURE) && getPatternState(name).getState().isValid()) {
            PatternError error = structureError();
            if (error != null) {
                invalidateStructure(name);
                getPatternState(name).setError(error);
                return;
            }
        }
        super.formStructure(name);
        if (!isFormed() || !name.equals(DEFAULT_STRUCTURE)) return;
        boolean outer = forming;
        forming = true;
        try {
            onStructureFormed();
        } finally {
            forming = outer;
        }
    }

    @Override
    public final void invalidateStructure(String name) {
        super.invalidateStructure(name);
        if (name.equals(DEFAULT_STRUCTURE)) onStructureInvalid();
    }

    /** A hatch that is switched over while the machine settles in changes what the recipes see, not the structure. */
    @Override
    public void rebuildRecipeHandlers() {
        if (forming) collectRecipeHandlers();
        else super.rebuildRecipeHandlers();
    }

    /** What is wrong with a structure whose every block is allowed, such as two tiers of a block that has to be one. */
    protected @Nullable PatternError structureError() {
        return null;
    }

    /** For machines with more than one size: takes the structure apart and looks for the size that is now wanted. */
    protected final void structureChanged() {
        if (!(getLevel() instanceof ServerLevel level)) return;
        PatternState state = getDefaultPatternState();
        if (isFormed()) invalidateStructure();
        MultiblockWorldSavedData.getOrCreate(level).removeMapping(state);
        state.getCache().clear();
        state.setState(PatternState.CheckState.UNINITIALIZED);
        checkAndFormStructure();
    }

    /** The structure stands, its hatches are known. */
    protected void onStructureFormed() {}

    /** The structure broke. */
    protected void onStructureInvalid() {}

    /** Lines below GregTech's (server side). */
    @Override
    public void addDisplayText(List<Component> textList) {}

    @Override
    public void handleDisplayClick(String id, ClickData click) {}

    /** The machine's own page, instead of the text panel. */
    protected @Nullable Widget createUIWidget() {
        return null;
    }

    @Override
    public void buildMainUI(ParentWidget<?> mainWidget, PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        Widget page = createUIWidget();
        Widget side = createSideWidget();
        if (page == null && side != null) {
            mainWidget.child(Flow.row().coverChildren().childPadding(4)
                    .child(getMainTextPanel(syncManager).margin(4, 2))
                    .child(UiHost.of("side", side, syncManager)));
        } else if (page == null) super.buildMainUI(mainWidget, guiData, syncManager, settings);
        else mainWidget.child(UiHost.of("page", page, syncManager));
        if (page instanceof SidePanelsPage panels) {
            mainWidget.child(SlotGroupWidget.playerInventory(false).left(panels.inventoryX).top(panels.inventoryY));
        }
    }

    /** A panel to the right of GregTech's text, such as the machine's own slots. */
    protected @Nullable Widget createSideWidget() {
        return null;
    }

    /** Whether {@link #createUIWidget} makes a {@link SidePanelsPage}, which has the player inventory in it. */
    protected boolean hasSidePanels() {
        return false;
    }

    @Override
    public MachineUIPanelBuilder getPanelBuilder(PosGuiData data, PanelSyncManager syncManager, UISettings settings) {
        return super.getPanelBuilder(data, syncManager, settings).attachInventory(!hasSidePanels());
    }

    @Override
    public List<IWidget> getWidgetsForDisplay(PanelSyncManager syncManager) {
        List<IWidget> widgets = super.getWidgetsForDisplay(syncManager);
        widgets.add(textWidget("text", syncManager));
        return widgets;
    }
}
