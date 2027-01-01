package com.ashfall.core.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** A line of text. A supplier's text is asked for on the server and sent when it changes. */
public class LabelWidget extends Widget {

    private final @Nullable Supplier<String> supplier;
    private @Nullable Component component;
    private String last = "";
    private int color = 0xFFFFFFFF;
    private boolean dropShadow = true;

    /** A translation key, or the text itself. */
    public LabelWidget(int x, int y, String text) {
        this(x, y, Component.translatable(text));
    }

    public LabelWidget(int x, int y, Component text) {
        super(x, y, 10, 10);
        this.supplier = null;
        this.component = text;
    }

    public LabelWidget(int x, int y, Supplier<String> text) {
        super(x, y, 10, 10);
        this.supplier = text;
    }

    public LabelWidget setTextColor(int color) {
        this.color = color == -1 ? -1 : 0xFF000000 | color;
        return this;
    }

    public LabelWidget setDropShadow(boolean dropShadow) {
        this.dropShadow = dropShadow;
        return this;
    }

    public void setComponent(Component component) {
        this.component = component;
    }

    @Override
    public void writeInitialData(RegistryFriendlyByteBuf buffer) {
        if (supplier == null) return;
        last = supplier.get();
        buffer.writeUtf(last);
    }

    @Override
    public void readInitialData(RegistryFriendlyByteBuf buffer) {
        if (supplier != null) last = buffer.readUtf();
    }

    @Override
    public void detectAndSendChanges() {
        if (supplier == null) return;
        String now = supplier.get();
        if (now.equals(last)) return;
        last = now;
        writeUpdateInfo(1, buffer -> buffer.writeUtf(now));
    }

    @Override
    public void readUpdateInfo(int id, RegistryFriendlyByteBuf buffer) {
        if (id == 1) last = buffer.readUtf();
    }

    @Override
    public void updateScreen() {
        if (supplier != null && isClientSideWidget()) last = supplier.get();
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        Component text = component != null ? component : Component.translatable(last);
        Position at = getPosition();
        setSize(Minecraft.getInstance().font.width(text), 10);
        graphics.text(Minecraft.getInstance().font, text, at.x, at.y, color, dropShadow);
    }
}
