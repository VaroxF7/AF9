package com.blakebr0.cucumber.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.text.NumberFormat;

public abstract class BaseContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    private static final Identifier SLOT_HIGHLIGHT_BACK_SPRITE = Identifier.withDefaultNamespace("container/slot_highlight_back");
    private static final Identifier SLOT_HIGHLIGHT_FRONT_SPRITE = Identifier.withDefaultNamespace("container/slot_highlight_front");

    protected Identifier bgTexture;
    protected int bgWidth;
    protected int bgHeight;
    protected int bgImgWidth;
    protected int bgImgHeight;

    public BaseContainerScreen(T container, Inventory inventory, Component title, Identifier bgTexture, int bgWidth, int bgHeight) {
        this(container, inventory, title, bgTexture, bgWidth, bgHeight, 256, 256);
    }

    public BaseContainerScreen(T container, Inventory inventory, Component title, Identifier bgTexture, int bgWidth, int bgHeight, int bgImgWidth, int bgImgHeight) {
        super(container, inventory, title, bgWidth, bgHeight);
        this.bgTexture = bgTexture;
        this.bgWidth = bgWidth;
        this.bgHeight = bgHeight;
        this.bgImgWidth = bgImgWidth;
        this.bgImgHeight = bgImgHeight;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gfx) {
        super.extractBackground(gfx);

        int x = this.getLeftPos();
        int y = this.getTopPos();

        gfx.blit(GuiPipeline.TEXTURED, this.bgTexture, x, y, 0, 0, this.bgWidth, this.bgHeight, this.bgImgWidth, this.bgImgHeight);
    }

    protected void extractGhostItem(GuiGraphicsExtractor gfx, int x, int y, ItemStack stack) {
        gfx.fakeItem(stack, x, y);
        gfx.blit(GuiPipeline.TEXTURED, this.bgTexture, x, y, x - this.leftPos, y - this.topPos, 16, 16, this.bgImgWidth, this.bgImgHeight, ARGB.white(0.67F));
    }

    protected static boolean isHoveringSlot(int x, int y, int mouseX, int mouseY) {
        return mouseX > x - 1 && mouseX < x + 16 && mouseY > y - 1 && mouseY < y + 16;
    }

    protected static void extractSlotHighlightBack(GuiGraphicsExtractor gfx, int x, int y) {
        gfx.blitSprite(GuiPipeline.TEXTURED, SLOT_HIGHLIGHT_BACK_SPRITE, x, y, 24, 24);
    }

    protected static void extractSlotHighlightFront(GuiGraphicsExtractor gfx, int x, int y) {
        gfx.blitSprite(GuiPipeline.TEXTURED, SLOT_HIGHLIGHT_FRONT_SPRITE, x, y, 24, 24);
    }

    protected static String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    protected static String number(Object number) {
        return NumberFormat.getInstance().format(number);
    }
}
