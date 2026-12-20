package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.CargoRocketMenu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import java.util.List;
import java.util.Optional;

/** The Cargo Rocket's hold: the vanilla chest look, with a fuel gauge on its right side. */
public class CargoRocketScreen extends AbstractContainerScreen<CargoRocketMenu> {

    private static final ResourceLocation CHEST = new ResourceLocation("textures/gui/container/generic_54.png");
    /** The gauge: a panel beside the chest. */
    private static final int GAUGE_X = 178, GAUGE_Y = 18, GAUGE_W = 24, GAUGE_H = 108;
    private static final int BAR_X = GAUGE_X + 4, BAR_Y = GAUGE_Y + 14, BAR_W = 16, BAR_H = 88;

    public CargoRocketScreen(CargoRocketMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        imageWidth = 176;
        imageHeight = 114 + CargoRocketMenu.ROWS * 18;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (isHovering(BAR_X, BAR_Y, BAR_W, BAR_H, mouseX, mouseY)) {
            Fluid fluid = fluid();
            Component name = fluid == Fluids.EMPTY ? Component.translatable("af9.fuel_loader.empty") : fluid.getFluidType().getDescription();
            graphics.renderTooltip(font, List.of(name, Component.translatable("af9.fuel_loader.amount", menu.fuel(), menu.capacity())),
                    Optional.empty(), mouseX, mouseY);
        }
    }

    private Fluid fluid() {
        int id = menu.fluidId();
        return id < 0 ? Fluids.EMPTY : BuiltInRegistries.FLUID.byId(id);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int rows = CargoRocketMenu.ROWS;
        graphics.blit(CHEST, leftPos, topPos, 0, 0, imageWidth, rows * 18 + 17);
        graphics.blit(CHEST, leftPos, topPos + rows * 18 + 17, 0, 126, imageWidth, 96);
        // the fuel gauge
        CargoLoaderScreen.panel(graphics, leftPos + GAUGE_X, topPos + GAUGE_Y, GAUGE_W, GAUGE_H);
        CargoLoaderScreen.tank(graphics, leftPos + BAR_X, topPos + BAR_Y, BAR_W, BAR_H, fluid(), menu.fuel(), menu.capacity());
        graphics.drawString(font, Component.translatable("af9.cargo_rocket.fuel_gauge"), leftPos + GAUGE_X + 3, topPos + GAUGE_Y + 3,
                CargoLoaderScreen.TEXT, false);
        int percent = menu.capacity() <= 0 ? 0 : (int) ((long) menu.fuel() * 100 / menu.capacity());
        graphics.drawString(font, percent + "%", leftPos + GAUGE_X + 3, topPos + GAUGE_Y + GAUGE_H - 9, CargoLoaderScreen.TEXT, false);
    }
}
