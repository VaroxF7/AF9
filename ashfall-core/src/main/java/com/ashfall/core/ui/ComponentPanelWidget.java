package com.ashfall.core.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import brachy.modularui.api.widget.Interactable;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Lines of text the server writes, with words in them that can be clicked ({@link #withButton}). */
public class ComponentPanelWidget extends Widget {

    private static final String BUTTON = "ashfall_button:";

    private final Consumer<List<Component>> text;
    private int maxWidth;
    private @Nullable BiConsumer<String, ClickData> clickHandler;
    private List<Component> lines = new ArrayList<>();
    private List<FormattedCharSequence> wrapped = List.of();
    private boolean changed;

    public ComponentPanelWidget(int x, int y, Consumer<List<Component>> text) {
        super(x, y, 0, 0);
        this.text = text;
    }

    /** A piece of text that calls the click handler with this id. */
    public static Component withButton(Component text, String id) {
        return text.copy().withStyle(style -> style.withInsertion(BUTTON + id));
    }

    /** Lines longer than this are broken. */
    public ComponentPanelWidget setMaxWidthLimit(int maxWidth) {
        this.maxWidth = maxWidth;
        return this;
    }

    public ComponentPanelWidget clickHandler(BiConsumer<String, ClickData> handler) {
        this.clickHandler = handler;
        return this;
    }

    private List<Component> ask() {
        List<Component> now = new ArrayList<>();
        text.accept(now);
        return now;
    }

    private static void write(RegistryFriendlyByteBuf buffer, List<Component> lines) {
        buffer.writeVarInt(lines.size());
        for (Component line : lines) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, line);
    }

    private void read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Component> read = new ArrayList<>(count);
        for (int i = 0; i < count; i++) read.add(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer));
        lines = read;
        changed = true;
    }

    @Override
    public void writeInitialData(RegistryFriendlyByteBuf buffer) {
        lines = ask();
        write(buffer, lines);
    }

    @Override
    public void readInitialData(RegistryFriendlyByteBuf buffer) {
        read(buffer);
    }

    @Override
    public void detectAndSendChanges() {
        List<Component> now = ask();
        if (now.equals(lines)) return;
        lines = now;
        writeUpdateInfo(1, buffer -> write(buffer, now));
    }

    @Override
    public void readUpdateInfo(int id, RegistryFriendlyByteBuf buffer) {
        if (id == 1) read(buffer);
    }

    private void wrap() {
        if (!changed) return;
        changed = false;
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> out = new ArrayList<>();
        int width = 0;
        for (Component line : lines) {
            if (maxWidth > 0) out.addAll(font.split(line, maxWidth));
            else out.add(line.getVisualOrderText());
        }
        for (FormattedCharSequence line : out) width = Math.max(width, font.width(line));
        wrapped = out;
        setSize(width, out.size() * (font.lineHeight + 2));
    }

    @Override
    public void updateScreen() {
        wrap();
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        wrap();
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
        Font font = Minecraft.getInstance().font;
        Position at = getPosition();
        for (int i = 0; i < wrapped.size(); i++) {
            graphics.text(font, wrapped.get(i), at.x, at.y + i * (font.lineHeight + 2), 0xFFFFFFFF);
        }
    }

    private @Nullable Style styleAt(double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        Position at = getPosition();
        int line = (int) Math.floor((mouseY - at.y) / (font.lineHeight + 2));
        if (line < 0 || line >= wrapped.size() || mouseX < at.x) return null;
        float[] x = { at.x };
        Style[] found = { null };
        wrapped.get(line).accept((index, style, codePoint) -> {
            x[0] += font.width(FormattedCharSequence.codepoint(codePoint, style));
            if (mouseX < x[0]) {
                found[0] = style;
                return false;
            }
            return true;
        });
        return found[0];
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Style style = styleAt(mouseX, mouseY);
        if (clickHandler == null || style == null || style.getInsertion() == null || !style.getInsertion().startsWith(BUTTON)) return false;
        String id = style.getInsertion().substring(BUTTON.length());
        ClickData click = new ClickData(button, Interactable.hasShiftDown(), Interactable.hasControlDown(), true);
        writeClientAction(1, buffer -> {
            buffer.writeUtf(id);
            click.write(buffer);
        });
        playButtonClickSound();
        clickHandler.accept(id, click);
        return true;
    }

    @Override
    public void handleClientAction(int id, RegistryFriendlyByteBuf buffer) {
        if (id != 1 || clickHandler == null) return;
        String clicked = buffer.readUtf();
        clickHandler.accept(clicked, ClickData.read(buffer));
    }
}
