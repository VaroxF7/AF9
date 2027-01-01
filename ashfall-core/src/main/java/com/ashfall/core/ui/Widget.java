package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;

import brachy.modularui.drawable.GuiDraw;
import brachy.modularui.api.widget.Interactable;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A rectangle of a page. The same tree of widgets is built on the server and on the client; a widget finds its other
 * half by its place in the tree, so both sides have to add the same widgets in the same order.
 * <p>
 * Server to client: {@link #detectAndSendChanges} runs every tick and calls {@link #writeUpdateInfo};
 * {@link #readUpdateInfo} gets it. Client to server: {@link #writeClientAction}, {@link #handleClientAction}.
 */
public class Widget {

    private int x, y;
    private int width, height;
    @Nullable WidgetGroup parent;
    @Nullable UiHost host;
    private String id = "";
    private boolean visible = true, active = true;
    private boolean clientSideWidget;
    protected @Nullable IGuiTexture backgroundTexture, hoverTexture, overlay;
    private List<Component> tooltips = List.of();

    public Widget(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    // ---- place ----

    /** The position on the page (the host's upper left corner is the origin). */
    public Position getPosition() {
        if (parent == null) return new Position(x, y);
        Position at = parent.getPosition();
        return new Position(at.x + x + parent.childOffsetX(), at.y + y + parent.childOffsetY());
    }

    /** The position in the group. */
    public Position getSelfPosition() {
        return new Position(x, y);
    }

    public Widget setSelfPosition(Position position) {
        return setSelfPosition(position.x, position.y);
    }

    public Widget setSelfPosition(int x, int y) {
        this.x = x;
        this.y = y;
        return this;
    }

    public Widget setSelfPositionY(int y) {
        this.y = y;
        return this;
    }

    public Size getSize() {
        return new Size(width, height);
    }

    public Widget setSize(int width, int height) {
        this.width = width;
        this.height = height;
        return this;
    }

    public Widget setId(String id) {
        this.id = id;
        return this;
    }

    public String getId() {
        return id;
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** Whether it and every group it is in is visible. */
    public boolean isShown() {
        return visible && (parent == null || parent.isShown());
    }

    public @Nullable WidgetGroup getParent() {
        return parent;
    }

    /** Nothing of this widget is sent. */
    public Widget setClientSideWidget() {
        this.clientSideWidget = true;
        return this;
    }

    public boolean isClientSideWidget() {
        return clientSideWidget;
    }

    // ---- look ----

    public Widget setBackground(@Nullable IGuiTexture... textures) {
        backgroundTexture = textures.length == 1 ? textures[0] : new GuiTextureGroup(textures);
        return this;
    }

    public Widget setHoverTexture(IGuiTexture... textures) {
        hoverTexture = textures.length == 1 ? textures[0] : new GuiTextureGroup(textures);
        return this;
    }

    public Widget setOverlay(@Nullable IGuiTexture overlay) {
        this.overlay = overlay;
        return this;
    }

    public Widget setHoverTooltips(Component... lines) {
        tooltips = List.of(lines);
        return this;
    }

    public Widget setHoverTooltips(List<Component> lines) {
        tooltips = List.copyOf(lines);
        return this;
    }

    /** Lines of keys. */
    public Widget setHoverTooltips(String... keys) {
        List<Component> lines = new ArrayList<>(keys.length);
        for (String key : keys) lines.add(Component.translatable(key));
        tooltips = lines;
        return this;
    }

    /** The tooltip under the mouse now, empty for none. */
    public List<Component> getTooltipTexts() {
        return tooltips;
    }

    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        Position at = getPosition();
        if (backgroundTexture != null) backgroundTexture.draw(graphics, mouseX, mouseY, at.x, at.y, width, height);
        if (hoverTexture != null && active && isMouseOverElement(mouseX, mouseY)) {
            hoverTexture.draw(graphics, mouseX, mouseY, at.x, at.y, width, height);
        }
        if (overlay != null) overlay.draw(graphics, mouseX, mouseY, at.x, at.y, width, height);
    }

    /** Drawn after every background: pictures that lie over other widgets. */
    public void drawInForeground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {}

    // ---- mouse; positions are on the page like getPosition() ----

    public boolean isMouseOverElement(double mouseX, double mouseY) {
        Position at = getPosition();
        return mouseX >= at.x && mouseY >= at.y && mouseX < at.x + width && mouseY < at.y + height;
    }

    public static boolean isMouseOver(int x, int y, int width, int height, double mouseX, double mouseY) {
        return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return false;
    }

    public boolean mouseWheelMove(double mouseX, double mouseY, double wheel) {
        return false;
    }

    protected static void playButtonClickSound() {
        Interactable.playButtonClickSound();
    }

    // ---- data ----

    public boolean isRemote() {
        return host != null && host.isRemote();
    }

    public void writeInitialData(RegistryFriendlyByteBuf buffer) {}

    public void readInitialData(RegistryFriendlyByteBuf buffer) {}

    /** Server, every tick. */
    public void detectAndSendChanges() {}

    /** Client, every tick. */
    public void updateScreen() {}

    public void readUpdateInfo(int id, RegistryFriendlyByteBuf buffer) {}

    public void handleClientAction(int id, RegistryFriendlyByteBuf buffer) {}

    /** To the client's half of this widget. */
    protected final void writeUpdateInfo(int id, Consumer<RegistryFriendlyByteBuf> writer) {
        if (host != null && !clientSideWidget) host.sendToClient(this, id, writer);
    }

    /** To the server's half of this widget. */
    protected final void writeClientAction(int id, Consumer<RegistryFriendlyByteBuf> writer) {
        if (host != null && !clientSideWidget) host.sendToServer(this, id, writer);
    }

    void attach(@Nullable UiHost host) {
        this.host = host;
    }
}
