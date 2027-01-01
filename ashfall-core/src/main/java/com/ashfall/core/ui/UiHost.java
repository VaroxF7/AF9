package com.ashfall.core.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;

import brachy.modularui.api.widget.IWidget;
import brachy.modularui.api.widget.Interactable;
import brachy.modularui.screen.viewport.ModularGuiContext;
import brachy.modularui.theme.WidgetThemeEntry;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.value.sync.SyncHandler;
import brachy.modularui.widget.ParentWidget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Puts a page of Ashfall's widgets into a ModularUI screen: draws it, hands it the mouse, and carries its data between
 * the two sides. Slots, tanks and text fields of the page become ModularUI's own at the same place.
 */
public class UiHost extends ParentWidget<UiHost> implements Interactable {

    private static final int INITIAL = 0, UPDATE = 1, ACTION = 2;

    private final WidgetGroup root;
    private final @Nullable PanelSyncManager syncManager;
    private final Data data = new Data();
    private @Nullable Widget followed;
    private int height;

    private UiHost(Widget page, @Nullable PanelSyncManager syncManager) {
        Size size = page.getSize();
        this.root = new WidgetGroup(0, 0, size.width, size.height);
        this.syncManager = syncManager;
        root.attach(this);
        root.addWidget(page);
        size(size.width, size.height);
        root.forEachDeep(this::makeReal);
    }

    /**
     * A page for a machine's screen.
     *
     * @param name unique on the screen
     */
    public static UiHost of(String name, Widget page, PanelSyncManager syncManager) {
        UiHost host = new UiHost(page, syncManager);
        syncManager.syncValue("ashfall:" + name, 0, host.data.allowC2S());
        return host;
    }

    /** A page that only the client has, such as a recipe's. */
    public static UiHost clientOnly(Widget page) {
        return new UiHost(page, null);
    }

    /** Takes the height of its page whenever that changes: for a page of text in a column. */
    public UiHost followHeight(int width) {
        followed = root.widgets.getFirst();
        root.setSize(width, 0);
        return width(width);
    }

    private void makeReal(Widget widget) {
        IWidget real = switch (widget) {
            case SlotWidget slot -> place(slot.make(), widget);
            case TankWidget tank -> place(tank.make(), widget);
            case TextFieldWidget field -> place(field.make(), widget);
            default -> null;
        };
        if (real != null && syncManager != null) child(real);
    }

    private static <W extends brachy.modularui.widget.Widget<W>> W place(W real, Widget widget) {
        Position at = widget.getPosition();
        Size size = widget.getSize();
        return real.left(at.x).top(at.y).size(size.width, size.height).setEnabledIf(self -> widget.isShown());
    }

    public boolean isRemote() {
        return syncManager == null || syncManager.isClient();
    }

    // ---- screen ----

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        root.drawInBackground(context.getGraphics(), mouseX(), mouseY(), context.getRenderPartialTicks());
        super.draw(context, widgetTheme);
    }

    @Override
    public void drawForeground(ModularGuiContext context) {
        super.drawForeground(context);
        root.drawInForeground(context.getGraphics(), mouseX(), mouseY(), context.getRenderPartialTicks());
        if (!isHovering()) return;
        Widget hovered = root.hovered(mouseX(), mouseY());
        if (hovered == null) return;
        List<Component> lines = hovered.getTooltipTexts();
        context.getGraphics().setComponentTooltipForNextFrame(Minecraft.getInstance().font, lines,
                context.getAbsMouseX(), context.getAbsMouseY());
    }

    private int mouseX() {
        return getContext().getMouseX();
    }

    private int mouseY() {
        return getContext().getMouseY();
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        root.updateScreen();
        if (followed != null && followed.getSize().height != height) {
            height = followed.getSize().height;
            root.setSize(root.getSize().width, height);
            height(height);
            scheduleResize();
        }
    }

    @Override
    public @NotNull Result onMousePressed(int button) {
        return root.mouseClicked(mouseX(), mouseY(), button) ? Result.SUCCESS : Result.IGNORE;
    }

    @Override
    public boolean onMouseReleased(int button) {
        return root.mouseReleased(mouseX(), mouseY(), button);
    }

    @Override
    public void onMouseDrag(int button, double dragX, double dragY) {
        root.mouseDragged(mouseX(), mouseY(), button, dragX, dragY);
    }

    @Override
    public boolean onMouseScrolled(double scrollX, double scrollY) {
        return root.mouseWheelMove(mouseX(), mouseY(), scrollY);
    }

    // ---- data ----

    void sendToClient(Widget widget, int id, Consumer<RegistryFriendlyByteBuf> writer) {
        if (!data.isValid() || isRemote()) return;
        data.syncToClient(UPDATE, buffer -> write(buffer, widget, id, writer));
    }

    void sendToServer(Widget widget, int id, Consumer<RegistryFriendlyByteBuf> writer) {
        if (!data.isValid() || !isRemote()) return;
        data.syncToServer(ACTION, buffer -> write(buffer, widget, id, writer));
    }

    private static void write(RegistryFriendlyByteBuf buffer, Widget widget, int id, Consumer<RegistryFriendlyByteBuf> writer) {
        List<Integer> path = new ArrayList<>();
        for (Widget at = widget; at.parent != null; at = at.parent) path.addFirst(at.parent.widgets.indexOf(at));
        buffer.writeVarInt(path.size());
        for (int index : path) buffer.writeVarInt(index);
        buffer.writeVarInt(id);
        writer.accept(buffer);
    }

    /** The widget a packet names, or null when this side's page has none there. */
    private @Nullable Widget find(RegistryFriendlyByteBuf buffer) {
        int depth = buffer.readVarInt();
        Widget at = root;
        for (int i = 0; i < depth; i++) {
            int index = buffer.readVarInt();
            if (!(at instanceof WidgetGroup group) || index < 0 || index >= group.widgets.size()) return null;
            at = group.widgets.get(index);
        }
        return at;
    }

    private final class Data extends SyncHandler<Data> {

        @Override
        public void detectAndSendChanges(boolean init) {
            if (isRemote()) return;
            if (init) syncToClient(INITIAL, root::writeInitialData);
            else root.detectAndSendChanges();
        }

        @Override
        public void readOnClient(int id, RegistryFriendlyByteBuf buffer) {
            if (id == INITIAL) {
                root.readInitialData(buffer);
            } else if (id == UPDATE) {
                Widget widget = find(buffer);
                if (widget != null) widget.readUpdateInfo(buffer.readVarInt(), buffer);
            }
        }

        @Override
        public void readOnServer(int id, RegistryFriendlyByteBuf buffer) {
            if (id != ACTION) return;
            Widget widget = find(buffer);
            if (widget != null && widget.isActive() && widget.isShown()) widget.handleClientAction(buffer.readVarInt(), buffer);
        }
    }
}
