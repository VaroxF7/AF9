package com.blakebr0.mysticalagriculture.client.screen;

import com.blakebr0.cucumber.client.screen.BaseContainerScreen;
import com.blakebr0.cucumber.client.screen.widget.EnergyBarWidget;
import com.blakebr0.cucumber.util.Formatting;
import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.container.EssenceFurnaceContainer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class EssenceFurnaceScreen extends BaseContainerScreen<EssenceFurnaceContainer> {
    private static final Identifier BACKGROUND = MysticalAgriculture.resource("textures/gui/furnace.png");

    public EssenceFurnaceScreen(EssenceFurnaceContainer container, Inventory inv, Component title) {
        super(container, inv, title, BACKGROUND, 176, 194);
    }

    @Override
    protected void init() {
        super.init();

        int x = this.getLeftPos();
        int y = this.getTopPos();

        this.addRenderableWidget(new EnergyBarWidget(x + 7, y + 17, this.menu::getEnergyStored, this.menu::getEnergyCapacity));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor gfx) {
        gfx.text(this.font, this.title, (this.imageWidth / 2 - this.font.width(this.title) / 2), 6, -12566464, false);
        gfx.text(this.font, this.playerInventoryTitle, 8, (this.imageHeight - 96 + 2), -12566464, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx) {
        int mouseX = gfx.mouseX();
        int mouseY = gfx.mouseY();
        int x = this.getLeftPos();
        int y = this.getTopPos();

        super.extractRenderState(gfx);

        if (this.menu.getFuelLeft() > 0 && mouseX > x + 30 && mouseX < x + 45 && mouseY > y + 39 && mouseY < y + 53) {
            gfx.setTooltipForNextFrame(this.font, Formatting.energy(this.menu.getFuelLeft()), mouseX, mouseY);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gfx) {
        super.extractBackground(gfx);

        int x = this.getLeftPos();
        int y = this.getTopPos();

        if (this.menu.getFuelItemValue() > 0) {
            int i = this.getBurnLeftScaled(13);
            gfx.blit(GuiPipeline.TEXTURED, BACKGROUND, x + 31, y + 52 - i, 176, 12 - i, 14, i + 1, 256, 256);
        }

        if (this.menu.getProgress() > 0) {
            int i2 = this.getProgressScaled(24);
            gfx.blit(GuiPipeline.TEXTURED, BACKGROUND, x + 98, y + 51, 176, 14, i2 + 1, 16, 256, 256);
        }
    }

    public int getProgressScaled(int pixels) {
        int i = this.menu.getProgress();
        int j = this.menu.getOperationTime();
        return j != 0 && i != 0 ? i * pixels / j : 0;
    }

    public int getBurnLeftScaled(int pixels) {
        int i = this.menu.getFuelLeft();
        int j = this.menu.getFuelItemValue();
        return (int) (j != 0 && i != 0 ? (long) i * pixels / j : 0);
    }
}
