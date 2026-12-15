package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.FuelLoaderMenu;
import com.af9.core.compat.adastra.logistics.WorkingAreaPacket;
import com.af9.core.compat.adastra.logistics.WorkingArea;
import com.af9.core.network.AF9Network;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;

/**
 * The Fuel Loader's screen: the container to empty, the container to fill, the tank as a bar (the fluid's own texture)
 * and a button that shows the working area in the world. Drawn with plain fills, like the Energizing Orb Mk2's.
 */
public class FuelLoaderScreen extends AbstractContainerScreen<FuelLoaderMenu> {

    private static final int PANEL = 0xFFC6C6C6;
    private static final int LIGHT = 0xFFFFFFFF;
    private static final int DARK = 0xFF555555;
    private static final int SLOT = 0xFF8B8B8B;
    private static final int SLOT_EDGE = 0xFF373737;
    private static final int BAR_BACK = 0xFF2B2B2B;

    private static final int BAR_X = 80, BAR_Y = 20, BAR_W = 18, BAR_H = 56;

    private Button areaButton;

    public FuelLoaderScreen(FuelLoaderMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        imageWidth = 176;
        imageHeight = 166;
        inventoryLabelY = 73;
    }

    @Override
    protected void init() {
        super.init();
        areaButton = addRenderableWidget(Button.builder(areaText(), button -> {
            WorkingArea area = area();
            if (area == null) return;
            boolean visible = !area.isWorkingAreaVisible();
            area.setWorkingAreaVisible(visible);
            AF9Network.CHANNEL.sendToServer(new WorkingAreaPacket(menu.pos(), visible));
            button.setMessage(areaText());
        }).bounds(leftPos + 112, topPos + 20, 54, 20).build());
    }

    private WorkingArea area() {
        return Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockEntity(menu.pos()) instanceof WorkingArea area ? area : null;
    }

    private Component areaText() {
        WorkingArea area = area();
        return Component.translatable(area != null && area.isWorkingAreaVisible()
                ? "af9.fuel_loader.area_hide" : "af9.fuel_loader.area_show");
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (isHovering(BAR_X, BAR_Y, BAR_W, BAR_H, mouseX, mouseY)) {
            Fluid fluid = fluid();
            Component name = fluid == Fluids.EMPTY ? Component.translatable("af9.fuel_loader.empty") : fluid.getFluidType().getDescription();
            graphics.renderTooltip(font, java.util.List.of(name,
                    Component.translatable("af9.fuel_loader.amount", menu.amount(), menu.capacity())), java.util.Optional.empty(), mouseX, mouseY);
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
        graphics.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        graphics.fill(x, y, x + imageWidth - 1, y + 1, LIGHT);
        graphics.fill(x, y, x + 1, y + imageHeight - 1, LIGHT);
        graphics.fill(x + 1, y + imageHeight - 1, x + imageWidth, y + imageHeight, DARK);
        graphics.fill(x + imageWidth - 1, y + 1, x + imageWidth, y + imageHeight, DARK);
        slotFrame(graphics, x + FuelLoaderMenu.SOURCE_X, y + FuelLoaderMenu.SOURCE_Y);
        slotFrame(graphics, x + FuelLoaderMenu.SINK_X, y + FuelLoaderMenu.SINK_Y);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) slotFrame(graphics, x + 8 + col * 18, y + 84 + row * 18);
        }
        for (int col = 0; col < 9; col++) slotFrame(graphics, x + 8 + col * 18, y + 142);
        // the tank: dark, then the fluid's texture up to the level
        graphics.fill(x + BAR_X - 1, y + BAR_Y - 1, x + BAR_X + BAR_W + 1, y + BAR_Y + BAR_H + 1, SLOT_EDGE);
        graphics.fill(x + BAR_X, y + BAR_Y, x + BAR_X + BAR_W, y + BAR_Y + BAR_H, BAR_BACK);
        int capacity = menu.capacity();
        int amount = menu.amount();
        Fluid fluid = fluid();
        if (capacity > 0 && amount > 0 && fluid != Fluids.EMPTY) {
            int height = Math.max(1, (int) ((long) BAR_H * amount / capacity));
            IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid);
            TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(look.getStillTexture());
            int tint = look.getTintColor();
            RenderSystem.setShaderColor((tint >> 16 & 0xFF) / 255F, (tint >> 8 & 0xFF) / 255F, (tint & 0xFF) / 255F, 1F);
            for (int drawn = 0; drawn < height; drawn += 16) {
                int slice = Math.min(16, height - drawn);
                graphics.blit(x + BAR_X, y + BAR_Y + BAR_H - drawn - slice, 0, BAR_W, slice, sprite);
            }
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        }
        // an arrow from the source down to the tank, one from the tank to the sink
        graphics.fill(x + 46, y + 31, x + 74, y + 33, DARK);
        graphics.fill(x + 46, y + 61, x + 74, y + 63, DARK);
        if (areaButton != null) areaButton.setMessage(areaText());
        int rejected = menu.rejectedFluidId();
        if (rejected >= 0) {
            Component name = net.minecraft.core.registries.BuiltInRegistries.FLUID.byId(rejected).getFluidType().getDescription();
            graphics.drawString(font, font.plainSubstrByWidth(Component.translatable("af9.fuel_loader.not_fuel", name).getString(), 160),
                    x + 8, y + 73, 0xFF9A1E1E, false);
        }
    }

    private static void slotFrame(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, SLOT_EDGE);
        graphics.fill(x, y, x + 16, y + 16, SLOT);
    }
}
