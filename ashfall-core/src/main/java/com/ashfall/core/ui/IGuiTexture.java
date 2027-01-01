package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Something that can be drawn into a rectangle: a widget's background, its picture, its overlay. */
@FunctionalInterface
public interface IGuiTexture {

    IGuiTexture EMPTY = (graphics, mouseX, mouseY, x, y, width, height) -> {};

    void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int width, int height);
}
