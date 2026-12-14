package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.CargoLoaderBlockEntity;
import com.af9.core.compat.adastra.logistics.CargoLoaderMenu;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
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

    public CargoLoaderScreen(CargoLoaderMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        imageWidth = 176;
        imageHeight = 224;
        inventoryLabelY = CargoLoaderMenu.PLAYER_Y - 11;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (isHovering(BAR_X, BAR_Y, BAR_W, BAR_H, mouseX, mouseY)) {
            Fluid fluid = fluid();
            Component name = fluid == Fluids.EMPTY ? Component.translatable("af9.fuel_loader.empty") : fluid.getFluidType().getDescription();
            graphics.renderTooltip(font, List.of(name, Component.translatable("af9.fuel_loader.amount", menu.tankAmount(), menu.tankCapacity())),
                    Optional.empty(), mouseX, mouseY);
        }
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
        tank(graphics, x + BAR_X, y + BAR_Y, BAR_W, BAR_H, fluid(), menu.tankAmount(), menu.tankCapacity());
        // the state lines
        Component pad = menu.hasPad() ? Component.translatable("af9.cargo_loader.pad", menu.padName())
                : Component.translatable("af9.cargo_loader.no_pad").withStyle(ChatFormatting.DARK_RED);
        graphics.drawString(font, pad, x + 8, y + 20, TEXT, false);
        Component rocket = switch (menu.rocketState()) {
            case CargoLoaderBlockEntity.ROCKET_READY -> Component.translatable("af9.cargo_loader.rocket_ready",
                    menu.rocketFuel(), menu.rocketFuelCapacity());
            case CargoLoaderBlockEntity.ROCKET_BUSY -> Component.translatable("af9.cargo_loader.rocket_busy");
            default -> Component.translatable("af9.cargo_loader.no_rocket");
        };
        graphics.drawString(font, rocket, x + 8, y + 32, TEXT, false);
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
