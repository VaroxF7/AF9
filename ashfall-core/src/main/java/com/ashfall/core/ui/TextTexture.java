package com.ashfall.core.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import brachy.modularui.drawable.GuiDraw;

/** A line of text in the middle of the rectangle (a translation key, or the text itself). */
public class TextTexture implements IGuiTexture {

    public enum TextType {
        /** As it is. */
        NORMAL,
        /** Moves back and forth when it is wider than its width. */
        ROLL
    }

    private final Component text;
    private int color = 0xFFFFFFFF, width;
    private float scale = 1, offsetX, offsetY;
    private TextType type = TextType.NORMAL;

    public TextTexture(String text) {
        this(Component.translatable(text));
    }

    public TextTexture(Component text) {
        this.text = text;
    }

    public TextTexture setWidth(int width) {
        this.width = width;
        return this;
    }

    public TextTexture setColor(int color) {
        this.color = color;
        return this;
    }

    public TextTexture setType(TextType type) {
        this.type = type;
        return this;
    }

    public TextTexture scale(float scale) {
        this.scale = scale;
        return this;
    }

    public TextTexture transform(float x, float y) {
        this.offsetX = x;
        this.offsetY = y;
        return this;
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float x, float y, int w, int h) {
        Font font = Minecraft.getInstance().font;
        float textWidth = font.width(text) * scale;
        float left = x + offsetX + (w - textWidth) / 2;
        float top = y + offsetY + (h - (font.lineHeight - 1) * scale) / 2;
        int room = (width > 0 ? Math.min(width, w) : w) - 4;
        boolean cut = type == TextType.ROLL && textWidth > room;
        if (cut) {
            graphics.enableScissor((int) x + 2, (int) y, (int) x + w - 2, (int) y + h);
            double phase = (System.currentTimeMillis() % 6000) / 6000.0;
            double share = phase < 0.5 ? phase * 2 : 2 - phase * 2;
            left = x + 2 - (float) (share * (textWidth - room));
        }
        GuiDraw.drawText(graphics, text, left, top, scale, color, true);
        if (cut) graphics.disableScissor();
    }
}
