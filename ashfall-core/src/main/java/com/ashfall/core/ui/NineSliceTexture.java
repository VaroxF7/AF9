package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import brachy.modularui.drawable.GuiDraw;

/** An image whose border keeps its size while the middle stretches. */
public class NineSliceTexture implements IGuiTexture {

    private final Identifier location;
    private final int imageWidth, imageHeight, border;

    public NineSliceTexture(Identifier location, int imageWidth, int imageHeight, int border) {
        this.location = location;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        this.border = border;
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int width, int height) {
        float[] u = { 0, (float) border / imageWidth, 1 - (float) border / imageWidth, 1 };
        float[] v = { 0, (float) border / imageHeight, 1 - (float) border / imageHeight, 1 };
        float[] px = { x, x + border, x + width - border, x + width };
        float[] py = { y, y + border, y + height - border, y + height };
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                float w = px[i + 1] - px[i], h = py[j + 1] - py[j];
                if (w > 0 && h > 0) GuiDraw.drawTexture(graphics, location, px[i], py[j], px[i] + w, py[j] + h, u[i], v[j], u[i + 1], v[j + 1]);
            }
        }
    }
}
