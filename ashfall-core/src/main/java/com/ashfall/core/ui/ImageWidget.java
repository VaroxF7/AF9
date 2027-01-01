package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.Supplier;

/** A picture, fixed or asked for anew each frame. */
public class ImageWidget extends Widget {

    private final Supplier<IGuiTexture> image;

    public ImageWidget(int x, int y, int width, int height, IGuiTexture image) {
        this(x, y, width, height, () -> image);
    }

    public ImageWidget(int x, int y, int width, int height, Supplier<IGuiTexture> image) {
        super(x, y, width, height);
        this.image = image;
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        IGuiTexture now = image.get();
        Position at = getPosition();
        if (now != null) now.draw(graphics, mouseX, mouseY, at.x, at.y, getSize().width, getSize().height);
    }
}
