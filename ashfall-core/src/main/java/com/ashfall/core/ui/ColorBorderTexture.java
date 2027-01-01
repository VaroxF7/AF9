package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A frame: inside the rectangle for a negative width, around it for a positive one. */
public class ColorBorderTexture implements IGuiTexture {

    private final int border, color;

    public ColorBorderTexture(int border, int color) {
        this.border = border;
        this.color = color;
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int width, int height) {
        int inset = border < 0 ? -border : 0;
        DrawerHelper.drawBorder(graphics, (int) x + inset, (int) y + inset, width - 2 * inset, height - 2 * inset, color,
                Math.abs(border));
    }
}
