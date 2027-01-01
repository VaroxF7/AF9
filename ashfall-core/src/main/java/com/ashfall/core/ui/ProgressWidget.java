package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.DoubleSupplier;

/** A progress bar of a recipe page. */
public class ProgressWidget extends Widget {

    /** A run of two seconds over and over, as recipe pages show it. */
    public static final DoubleSupplier JEIProgress = () -> Math.abs(System.currentTimeMillis() % 2000) / 2000.0;

    private final DoubleSupplier progress;
    private final IGuiTexture texture;

    public ProgressWidget(DoubleSupplier progress, int x, int y, int width, int height, IGuiTexture texture) {
        super(x, y, width, height);
        this.progress = progress;
        this.texture = texture;
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        if (texture instanceof ProgressTexture bar) bar.setProgress(progress.getAsDouble());
        Position at = getPosition();
        texture.draw(graphics, mouseX, mouseY, at.x, at.y, getSize().width, getSize().height);
    }
}
