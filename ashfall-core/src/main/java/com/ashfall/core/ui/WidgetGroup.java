package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.RegistryFriendlyByteBuf;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** A widget with widgets in it; their positions count from its upper left corner. */
public class WidgetGroup extends Widget {

    protected final List<Widget> widgets = new ArrayList<>();

    public WidgetGroup(int x, int y, int width, int height) {
        super(x, y, width, height);
    }

    public WidgetGroup addWidget(Widget widget) {
        return addWidget(widgets.size(), widget);
    }

    public WidgetGroup addWidget(int index, Widget widget) {
        widgets.add(index, widget);
        widget.parent = this;
        widget.attach(host);
        return this;
    }

    public void removeWidget(Widget widget) {
        if (widgets.remove(widget)) {
            widget.parent = null;
            widget.attach(null);
        }
    }

    public void clearAllWidgets() {
        for (Widget widget : List.copyOf(widgets)) removeWidget(widget);
    }

    public List<Widget> getWidgets() {
        return Collections.unmodifiableList(widgets);
    }

    /** The widgets of a class in this group and the groups in it. */
    public <T extends Widget> List<T> getWidgetsByType(Class<T> type) {
        List<T> found = new ArrayList<>();
        forEachDeep(widget -> {
            if (type.isInstance(widget)) found.add(type.cast(widget));
        });
        return found;
    }

    public @Nullable Widget getFirstWidgetById(Predicate<String> id) {
        Widget[] found = { null };
        forEachDeep(widget -> {
            if (found[0] == null && id.test(widget.getId())) found[0] = widget;
        });
        return found[0];
    }

    /** Every widget below this group. */
    public void forEachDeep(Consumer<Widget> action) {
        for (Widget widget : widgets) {
            action.accept(widget);
            if (widget instanceof WidgetGroup group) group.forEachDeep(action);
        }
    }

    /** How far the content is scrolled. */
    protected int childOffsetX() {
        return 0;
    }

    protected int childOffsetY() {
        return 0;
    }

    @Override
    void attach(@Nullable UiHost host) {
        super.attach(host);
        for (Widget widget : widgets) widget.attach(host);
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        for (Widget widget : List.copyOf(widgets)) {
            if (widget.isVisible()) widget.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        }
    }

    @Override
    public void drawInForeground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        for (Widget widget : List.copyOf(widgets)) {
            if (widget.isVisible()) widget.drawInForeground(graphics, mouseX, mouseY, partialTicks);
        }
    }

    /** The topmost widget with a tooltip under the mouse. */
    @Nullable
    Widget hovered(double mouseX, double mouseY) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            Widget widget = widgets.get(i);
            if (!widget.isVisible()) continue;
            if (widget instanceof WidgetGroup group) {
                Widget below = group.hovered(mouseX, mouseY);
                if (below != null) return below;
            }
            if (widget.isMouseOverElement(mouseX, mouseY) && !widget.getTooltipTexts().isEmpty()) return widget;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            Widget widget = widgets.get(i);
            if (widget.isVisible() && widget.isActive() && widget.mouseClicked(mouseX, mouseY, button)) return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean used = false;
        for (Widget widget : List.copyOf(widgets)) used |= widget.mouseReleased(mouseX, mouseY, button);
        return used;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            Widget widget = widgets.get(i);
            if (widget.isVisible() && widget.isActive() && widget.mouseDragged(mouseX, mouseY, button, dragX, dragY)) return true;
        }
        return false;
    }

    @Override
    public boolean mouseWheelMove(double mouseX, double mouseY, double wheel) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            Widget widget = widgets.get(i);
            if (widget.isVisible() && widget.isActive() && widget.mouseWheelMove(mouseX, mouseY, wheel)) return true;
        }
        return false;
    }

    @Override
    public void writeInitialData(RegistryFriendlyByteBuf buffer) {
        for (Widget widget : widgets) {
            if (!widget.isClientSideWidget()) widget.writeInitialData(buffer);
        }
    }

    @Override
    public void readInitialData(RegistryFriendlyByteBuf buffer) {
        for (Widget widget : widgets) {
            if (!widget.isClientSideWidget()) widget.readInitialData(buffer);
        }
    }

    @Override
    public void detectAndSendChanges() {
        for (Widget widget : List.copyOf(widgets)) {
            if (!widget.isClientSideWidget()) widget.detectAndSendChanges();
        }
    }

    @Override
    public void updateScreen() {
        for (Widget widget : List.copyOf(widgets)) widget.updateScreen();
    }
}
