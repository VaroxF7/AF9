package com.ashfall.space.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

import com.ashfall.space.AshfallSpace;
import com.ashfall.space.entity.RocketEntity;
import com.ashfall.space.menu.RocketMenu;

public class RocketScreen extends AbstractContainerScreen<RocketMenu> {
    private static final Identifier TEXTURE = AshfallSpace.id("textures/gui/rocket.png");
    private static final int GAUGE_X = 152;
    private static final int GAUGE_Y = 20;
    private static final int GAUGE_W = 14;
    private static final int GAUGE_H = 54;

    public RocketScreen(RocketMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 184);
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight, 256, 256);
        int filled = Math.round((float) GAUGE_H * this.menu.rocket().fuel() / RocketEntity.TANK);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, this.leftPos + GAUGE_X, this.topPos + GAUGE_Y + GAUGE_H - filled, 176, GAUGE_H - filled, GAUGE_W, filled, 256, 256);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFE9E7DE, false);
        graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFFADB0B1, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int x = graphics.mouseX() - this.leftPos;
        int y = graphics.mouseY() - this.topPos;
        if (x >= GAUGE_X - 1 && x < GAUGE_X + GAUGE_W + 1 && y >= GAUGE_Y - 1 && y < GAUGE_Y + GAUGE_H + 1) {
            graphics.setTooltipForNextFrame(Component.translatable("gui.ashfall_space.fuel", this.menu.rocket().fuel(), RocketEntity.TANK), graphics.mouseX(), graphics.mouseY());
        }
    }
}
