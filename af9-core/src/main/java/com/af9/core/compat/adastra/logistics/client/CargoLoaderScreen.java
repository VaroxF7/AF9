package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.CargoLoaderBlockEntity;
import com.af9.core.compat.adastra.logistics.CargoLoaderMenu;
import com.af9.core.compat.adastra.logistics.CargoLoaderPacket;
import com.af9.core.compat.adastra.logistics.CargoRoute;
import com.af9.core.network.AF9Network;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.GlobalPos;
import org.jetbrains.annotations.Nullable;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;

import java.util.List;
import java.util.Optional;

/**
 * The Cargo Loader's screen: the pad and the rocket on it (state and fuel), the fuel tank, the cargo slots. Drawn with plain
 * fills like the other loader screens.
 */
public class CargoLoaderScreen extends AbstractContainerScreen<CargoLoaderMenu> {

    static final int PANEL = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, DARK = 0xFF555555, SLOT = 0xFF8B8B8B, SLOT_EDGE = 0xFF373737,
            BAR_BACK = 0xFF2B2B2B, TEXT = 0xFF404040;
    /** The tank bar. */
    static final int BAR_X = 152, BAR_Y = 20, BAR_W = 16, BAR_H = 64;

    /** The drop-down: the closed button and the list under it. */
    static final int DD_X = 8, DD_Y = 44, DD_W = 140, DD_H = 14, ROW_H = 12, ROWS = 5;

    private static final int[] UNIT_SECONDS = {1, 60, 3600};
    private static final String[] UNIT_NAMES = {"s", "min", "h"};

    private EditBox nameBox;
    private EditBox valueBox;
    private Button modeButton;
    private Button unitButton;
    private CargoLoaderBlockEntity.Mode shownMode;
    private int unit;
    private Button launchButton;
    @Nullable
    private GlobalPos selected;
    private boolean open;
    private int scroll;

    public CargoLoaderScreen(CargoLoaderMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        imageWidth = 176;
        imageHeight = CargoLoaderMenu.PLAYER_Y + 82;
        inventoryLabelY = CargoLoaderMenu.PLAYER_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        selected = selected == null ? menu.initialTarget() : selected;
        nameBox = new EditBox(font, leftPos + 8, topPos + 17, 138, 12, Component.translatable("af9.cargo_loader.pad_name"));
        nameBox.setMaxLength(32);
        nameBox.setValue(menu.padName());
        nameBox.setBordered(true);
        nameBox.setVisible(menu.hasPad());
        nameBox.setResponder(text -> {
            if (!text.isBlank()) AF9Network.CHANNEL.sendToServer(CargoLoaderPacket.rename(menu.pos(), text));
        });
        addRenderableWidget(nameBox);
        launchButton = addRenderableWidget(Button.builder(Component.translatable("af9.cargo_loader.launch"),
                button -> AF9Network.CHANNEL.sendToServer(CargoLoaderPacket.launch(menu.pos())))
                .bounds(leftPos + 8, topPos + 78, 52, 14).build());
        modeButton = addRenderableWidget(Button.builder(Component.empty(),
                button -> AF9Network.CHANNEL.sendToServer(CargoLoaderPacket.mode(menu.pos(), menu.mode().next().ordinal())))
                .bounds(leftPos + 8, topPos + 61, 92, 14).build());
        valueBox = new EditBox(font, leftPos + 102, topPos + 61, 28, 14, Component.translatable("af9.cargo_loader.value"));
        valueBox.setMaxLength(6);
        valueBox.setFilter(text -> text.matches("\\d{0,6}"));
        valueBox.setResponder(text -> sendValue());
        addRenderableWidget(valueBox);
        unitButton = addRenderableWidget(Button.builder(Component.literal(UNIT_NAMES[unit]), button -> {
            unit = (unit + 1) % UNIT_NAMES.length;
            button.setMessage(Component.literal(UNIT_NAMES[unit]));
            sendValue();
        }).bounds(leftPos + 132, topPos + 61, 16, 14).build());
        shownMode = null;
        syncMode();
    }

    /** When the loader's mode changes: the button text, and whether the value box and unit button are there. */
    private void syncMode() {
        CargoLoaderBlockEntity.Mode mode = menu.mode();
        if (mode == shownMode) return;
        shownMode = mode;
        modeButton.setMessage(Component.translatable("af9.cargo_loader.mode." + mode.name().toLowerCase(java.util.Locale.ROOT)));
        boolean wait = mode == CargoLoaderBlockEntity.Mode.WAIT;
        boolean fuel = mode == CargoLoaderBlockEntity.Mode.FUEL;
        valueBox.visible = wait || fuel;
        unitButton.visible = wait;
        valueBox.setEditable(wait || fuel);
        if (wait) {
            int seconds = menu.waitSeconds();
            unit = seconds % 3600 == 0 ? 2 : seconds % 60 == 0 ? 1 : 0;
            unitButton.setMessage(Component.literal(UNIT_NAMES[unit]));
            setBoxQuietly(Integer.toString(seconds / UNIT_SECONDS[unit]));
        } else if (fuel) {
            setBoxQuietly(Integer.toString(menu.fuelPercent()));
        }
    }

    /** Sends the number in the box (in seconds, for the wait mode) to the loader. */
    private void sendValue() {
        String text = valueBox.getValue();
        if (text.isEmpty() || shownMode == null) return;
        int number;
        try {
            number = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return;
        }
        int value = shownMode == CargoLoaderBlockEntity.Mode.WAIT ? (int) Math.min(360_000L, (long) number * UNIT_SECONDS[unit]) : number;
        AF9Network.CHANNEL.sendToServer(CargoLoaderPacket.value(menu.pos(), value));
    }

    /** Sets the number without the responder sending it back to the server. */
    private void setBoxQuietly(String text) {
        CargoLoaderBlockEntity.Mode keep = shownMode;
        shownMode = null;
        valueBox.setValue(text);
        shownMode = keep;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        nameBox.setVisible(menu.hasPad());
        syncMode();
        launchButton.active = menu.routeStatus() == CargoRoute.Status.OK;
    }

    private String selectedName() {
        if (selected == null) return null;
        for (CargoLoaderMenu.Entry entry : menu.destinations()) if (entry.pos().equals(selected)) return entry.name();
        return "?";
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (nameBox.isFocused() && key != 256) return nameBox.keyPressed(key, scan, modifiers) || nameBox.canConsumeInput();
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = leftPos + DD_X;
        int y = topPos + DD_Y;
        if (open) {
            // the list is on top of everything
            int index = (int) ((mouseY - (y + DD_H)) / ROW_H) + scroll;
            if (mouseX >= x && mouseX < x + DD_W && mouseY >= y + DD_H && mouseY < y + DD_H + ROWS * ROW_H
                    && index >= 0 && index < menu.destinations().size()) {
                CargoLoaderMenu.Entry entry = menu.destinations().get(index);
                selected = entry.pos();
                AF9Network.CHANNEL.sendToServer(CargoLoaderPacket.select(menu.pos(), entry.pos()));
            }
            open = false;
            return true;
        }
        if (mouseX >= x && mouseX < x + DD_W && mouseY >= y && mouseY < y + DD_H && button == 0) {
            open = !menu.destinations().isEmpty();
            scroll = 0;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (open) {
            scroll = Math.max(0, Math.min(Math.max(0, menu.destinations().size() - ROWS), scroll - (int) Math.signum(delta)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (open) renderList(graphics, mouseX, mouseY);
        if (isHovering(BAR_X, BAR_Y, BAR_W, BAR_H, mouseX, mouseY)) {
            Fluid fluid = fluid();
            Component name = fluid == Fluids.EMPTY ? Component.translatable("af9.fuel_loader.empty") : fluid.getFluidType().getDescription();
            graphics.renderTooltip(font, List.of(name, Component.translatable("af9.fuel_loader.amount", menu.tankAmount(), menu.tankCapacity())),
                    Optional.empty(), mouseX, mouseY);
        }
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = leftPos + DD_X;
        int y = topPos + DD_Y + DD_H;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        List<CargoLoaderMenu.Entry> list = menu.destinations();
        int shown = Math.min(ROWS, list.size());
        graphics.fill(x - 1, y, x + DD_W + 1, y + shown * ROW_H + 1, SLOT_EDGE);
        for (int i = 0; i < shown; i++) {
            int index = i + scroll;
            if (index >= list.size()) break;
            int rowY = y + i * ROW_H;
            boolean hover = mouseX >= x && mouseX < x + DD_W && mouseY >= rowY && mouseY < rowY + ROW_H;
            graphics.fill(x, rowY, x + DD_W, rowY + ROW_H, hover ? 0xFF5A6E9A : 0xFF2B2B2B);
            graphics.drawString(font, font.plainSubstrByWidth(list.get(index).name(), DD_W - 6), x + 3, rowY + 2, 0xFFFFFFFF, false);
        }
        graphics.pose().popPose();
    }

    private Fluid fluid() {
        int id = menu.fluidId();
        return id < 0 ? Fluids.EMPTY : BuiltInRegistries.FLUID.byId(id);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        panel(graphics, x, y, imageWidth, imageHeight);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) slotFrame(graphics, x + CargoLoaderMenu.SLOTS_X + col * 18, y + CargoLoaderMenu.SLOTS_Y + row * 18);
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) slotFrame(graphics, x + 8 + col * 18, y + CargoLoaderMenu.PLAYER_Y + row * 18);
        }
        for (int col = 0; col < 9; col++) slotFrame(graphics, x + 8 + col * 18, y + CargoLoaderMenu.PLAYER_Y + 58);
        slotFrame(graphics, x + CargoLoaderMenu.FUEL_X, y + CargoLoaderMenu.FUEL_Y);
        tank(graphics, x + BAR_X, y + BAR_Y, BAR_W, BAR_H, fluid(), menu.tankAmount(), menu.tankCapacity());
        // the state lines
        if (!menu.hasPad()) graphics.drawString(font, Component.translatable("af9.cargo_loader.no_pad").withStyle(ChatFormatting.DARK_RED),
                x + 8, y + 19, TEXT, false);
        Component rocket = switch (menu.rocketState()) {
            case CargoLoaderBlockEntity.ROCKET_READY -> Component.translatable("af9.cargo_loader.rocket_ready",
                    menu.rocketFuel(), menu.rocketFuelCapacity());
            case CargoLoaderBlockEntity.ROCKET_BUSY -> Component.translatable("af9.cargo_loader.rocket_busy");
            default -> Component.translatable("af9.cargo_loader.no_rocket");
        };
        graphics.drawString(font, font.plainSubstrByWidth(rocket.getString(), 140), x + 8, y + 32, TEXT, false);
        int rejected = menu.rejectedFluidId();
        if (rejected >= 0) {
            Component name = BuiltInRegistries.FLUID.byId(rejected).getFluidType().getDescription();
            graphics.drawString(font, font.plainSubstrByWidth(Component.translatable("af9.fuel_loader.not_fuel", name).getString(), 160),
                    x + 8, y + 94, 0xFF9A1E1E, false);
        }
        // the drop-down button
        String name = selectedName();
        graphics.fill(x + DD_X - 1, y + DD_Y - 1, x + DD_X + DD_W + 1, y + DD_Y + DD_H + 1, SLOT_EDGE);
        graphics.fill(x + DD_X, y + DD_Y, x + DD_X + DD_W, y + DD_Y + DD_H, SLOT);
        Component label = name == null ? Component.translatable("af9.cargo_loader.select")
                : Component.translatable("af9.cargo_loader.destination", name);
        graphics.drawString(font, font.plainSubstrByWidth(label.getString(), DD_W - 14), x + DD_X + 3, y + DD_Y + 3, 0xFFFFFFFF, false);
        if (shownMode == CargoLoaderBlockEntity.Mode.FUEL) graphics.drawString(font, "%", x + 132, y + 65, TEXT, false);
        graphics.drawString(font, open ? "^" : "v", x + DD_X + DD_W - 9, y + DD_Y + 3, 0xFFFFFFFF, false);
        // the verdict
        CargoRoute.Status status = menu.routeStatus();
        boolean ok = status == CargoRoute.Status.OK;
        Component verdict = ok ? Component.translatable("af9.cargo_loader.status.ok", menu.routeCost())
                : Component.translatable("af9.cargo_loader.status." + status.name().toLowerCase(java.util.Locale.ROOT),
                        menu.routeCost());
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(verdict, 84);
        for (int i = 0; i < Math.min(lines.size(), 2); i++) {
            graphics.drawString(font, lines.get(i), x + 64, y + 79 + i * 9, ok ? 0xFF1E7A1E : 0xFF9A1E1E, false);
        }
    }

    static void panel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, PANEL);
        graphics.fill(x, y, x + w - 1, y + 1, LIGHT);
        graphics.fill(x, y, x + 1, y + h - 1, LIGHT);
        graphics.fill(x + 1, y + h - 1, x + w, y + h, DARK);
        graphics.fill(x + w - 1, y + 1, x + w, y + h, DARK);
    }

    static void slotFrame(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, SLOT_EDGE);
        graphics.fill(x, y, x + 16, y + 16, SLOT);
    }

    static void tank(GuiGraphics graphics, int x, int y, int w, int h, Fluid fluid, int amount, int capacity) {
        graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, SLOT_EDGE);
        graphics.fill(x, y, x + w, y + h, BAR_BACK);
        if (capacity <= 0 || amount <= 0 || fluid == Fluids.EMPTY) return;
        int height = Math.max(1, (int) ((long) h * amount / capacity));
        IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid);
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(look.getStillTexture());
        int tint = look.getTintColor();
        RenderSystem.setShaderColor((tint >> 16 & 0xFF) / 255F, (tint >> 8 & 0xFF) / 255F, (tint & 0xFF) / 255F, 1F);
        for (int drawn = 0; drawn < height; drawn += 16) {
            int slice = Math.min(16, height - drawn);
            graphics.blit(x, y + h - drawn - slice, 0, w, slice, sprite);
        }
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
    }
}
