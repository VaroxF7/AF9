package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Rectangles. */
public final class DrawerHelper {

    private DrawerHelper() {}

    public static void drawSolidRect(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + height, color);
    }

    /** A frame around the rectangle, outside of it. */
    public static void drawBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int color,
                                  int border) {
        graphics.fill(x - border, y - border, x + width + border, y, color);
        graphics.fill(x - border, y + height, x + width + border, y + height + border, color);
        graphics.fill(x - border, y, x, y + height, color);
        graphics.fill(x + width, y, x + width + border, y + height, color);
    }
}
