package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import brachy.modularui.drawable.GuiDraw;

/** An image file, or a part of one, stretched over the rectangle. */
public class ResourceTexture implements IGuiTexture {

    public final Identifier location;
    private final float u, v, width, height;

    public ResourceTexture(String location) {
        this(Identifier.parse(location), 0, 0, 1, 1);
    }

    public ResourceTexture(Identifier location, float u, float v, float width, float height) {
        this.location = location;
        this.u = u;
        this.v = v;
        this.width = width;
        this.height = height;
    }

    /** A part of this texture, in shares of its width and height. */
    public ResourceTexture getSubTexture(double x, double y, double partWidth, double partHeight) {
        return new ResourceTexture(location, (float) (u + x * width), (float) (v + y * height),
                (float) (partWidth * width), (float) (partHeight * height));
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int w, int h) {
        GuiDraw.drawTexture(graphics, location, x, y, x + w, y + h, u, v, u + width, v + height);
    }

    /** Draws the left, right, upper or lower share of the texture at its place in the rectangle. */
    void drawShare(GuiGraphicsExtractor graphics, float x, float y, int w, int h, FillDirection direction, double share) {
        float s = (float) Math.clamp(share, 0.0, 1.0);
        if (s <= 0) return;
        float x0 = direction == FillDirection.RIGHT_TO_LEFT ? 1 - s : 0;
        float y0 = direction == FillDirection.DOWN_TO_UP ? 1 - s : 0;
        float sx = direction == FillDirection.LEFT_TO_RIGHT || direction == FillDirection.RIGHT_TO_LEFT ? s : 1;
        float sy = direction == FillDirection.UP_TO_DOWN || direction == FillDirection.DOWN_TO_UP ? s : 1;
        GuiDraw.drawTexture(graphics, location, x + x0 * w, y + y0 * h, x + (x0 + sx) * w, y + (y0 + sy) * h,
                u + x0 * width, v + y0 * height, u + (x0 + sx) * width, v + (y0 + sy) * height);
    }
}
