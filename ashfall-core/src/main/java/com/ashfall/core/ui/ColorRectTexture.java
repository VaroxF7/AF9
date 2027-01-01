package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** One colour. */
public class ColorRectTexture implements IGuiTexture {

    private final int color;
    private int radius;

    public ColorRectTexture(int color) {
        this.color = color;
    }

    /** Cuts the corners by so many pixels. */
    public ColorRectTexture setRadius(int radius) {
        this.radius = radius;
        return this;
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int width, int height) {
        int left = (int) x, top = (int) y;
        int cut = Math.min(radius, Math.min(width, height) / 2);
        for (int i = 0; i < cut; i++) {
            graphics.fill(left + cut - i, top + i, left + width - cut + i, top + i + 1, color);
            graphics.fill(left + cut - i, top + height - i - 1, left + width - cut + i, top + height - i, color);
        }
        graphics.fill(left, top + cut, left + width, top + height - cut, color);
    }
}
