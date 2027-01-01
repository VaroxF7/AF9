package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A progress bar: the empty picture, and over it the share of the full one that is done. */
public class ProgressTexture implements IGuiTexture {

    private final ResourceTexture empty, full;
    private FillDirection direction = FillDirection.LEFT_TO_RIGHT;
    private double progress;

    public ProgressTexture(ResourceTexture empty, ResourceTexture full) {
        this.empty = empty;
        this.full = full;
    }

    public ProgressTexture setFillDirection(FillDirection direction) {
        this.direction = direction;
        return this;
    }

    public void setProgress(double progress) {
        this.progress = progress;
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int width, int height) {
        empty.draw(graphics, mouseX, mouseY, x, y, width, height);
        full.drawShare(graphics, x, y, width, height, direction, progress);
    }
}
