package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import org.jetbrains.annotations.Nullable;

/** A window onto content that is taller than it: the mouse wheel moves it, or the bar on the right. */
public class DraggableScrollableWidgetGroup extends WidgetGroup {

    private static final int STEP = 12;

    private int scroll, barWidth;
    private @Nullable IGuiTexture barBackground, bar;
    private boolean dragging;

    public DraggableScrollableWidgetGroup(int x, int y, int width, int height) {
        super(x, y, width, height);
    }

    public DraggableScrollableWidgetGroup setYScrollBarWidth(int width) {
        this.barWidth = width;
        return this;
    }

    public DraggableScrollableWidgetGroup setYBarStyle(@Nullable IGuiTexture background, @Nullable IGuiTexture bar) {
        this.barBackground = background;
        this.bar = bar;
        return this;
    }

    private int contentHeight() {
        int bottom = 0;
        for (Widget widget : widgets) {
            if (widget.isVisible()) bottom = Math.max(bottom, widget.getSelfPosition().y + widget.getSize().height);
        }
        return bottom;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight() - getSize().height);
    }

    @Override
    protected int childOffsetY() {
        return -scroll;
    }

    private int barHeight() {
        return Math.max(8, getSize().height * getSize().height / Math.max(1, contentHeight()));
    }

    private boolean overBar(double mouseX, double mouseY) {
        Position at = getPosition();
        return maxScroll() > 0 && isMouseOver(at.x + getSize().width - barWidth, at.y, barWidth, getSize().height, mouseX, mouseY);
    }

    private void scrollTo(double mouseY) {
        int room = Math.max(1, getSize().height - barHeight());
        scroll = (int) Math.round(Math.clamp((mouseY - getPosition().y - barHeight() / 2.0) / room, 0.0, 1.0) * maxScroll());
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        scroll = Math.clamp(scroll, 0, maxScroll());
        Position at = getPosition();
        int width = getSize().width, height = getSize().height;
        graphics.enableScissor(at.x, at.y, at.x + width, at.y + height);
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        graphics.disableScissor();
        if (barWidth <= 0 || maxScroll() <= 0) return;
        int x = at.x + width - barWidth;
        if (barBackground != null) barBackground.draw(graphics, mouseX, mouseY, x, at.y, barWidth, height);
        int y = at.y + (height - barHeight()) * scroll / maxScroll();
        if (bar != null) bar.draw(graphics, mouseX, mouseY, x, y, barWidth, barHeight());
    }

    @Override
    @Nullable
    Widget hovered(double mouseX, double mouseY) {
        return isMouseOverElement(mouseX, mouseY) ? super.hovered(mouseX, mouseY) : null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!isMouseOverElement(mouseX, mouseY)) return false;
        if (overBar(mouseX, mouseY)) {
            dragging = true;
            scrollTo(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            scrollTo(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseWheelMove(double mouseX, double mouseY, double wheel) {
        if (!isMouseOverElement(mouseX, mouseY) || maxScroll() <= 0) return false;
        scroll = Math.clamp(scroll - (int) Math.round(wheel * STEP), 0, maxScroll());
        return true;
    }
}
