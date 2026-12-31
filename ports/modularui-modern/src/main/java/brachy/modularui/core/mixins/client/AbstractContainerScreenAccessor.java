package brachy.modularui.core.mixins.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.inventory.SlotWidget;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Set;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

    @Mutable
    @Accessor
    void setImageWidth(int v);

    @Mutable
    @Accessor
    void setImageHeight(int v);

    @Accessor
    void setLeftPos(int v);

    @Accessor
    void setTopPos(int v);

    @Accessor("isQuickCrafting")
    boolean getIsQuickCrafting();

    @Accessor
    Set<SlotWidget> getQuickCraftSlots();

    @Accessor
    int getQuickCraftingType();

    @Invoker
    void invokeRecalculateQuickCraftRemaining();

    @Accessor
    int getQuickCraftingRemainder();

    @Invoker
    void invokeExtractLabels(GuiGraphicsExtractor guiGraphics);

    @Invoker
    void invokeExtractBackground(GuiGraphicsExtractor guiGraphics);
}
