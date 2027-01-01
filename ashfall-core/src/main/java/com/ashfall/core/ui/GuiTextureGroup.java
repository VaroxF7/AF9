package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Several textures on top of each other, the first at the bottom. */
public class GuiTextureGroup implements IGuiTexture {

    private final IGuiTexture[] textures;

    public GuiTextureGroup(IGuiTexture... textures) {
        this.textures = textures;
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int width, int height) {
        for (IGuiTexture texture : textures) {
            if (texture != null) texture.draw(graphics, mouseX, mouseY, x, y, width, height);
        }
    }
}
