package com.ashfall.core.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.RegistryFriendlyByteBuf;

import brachy.modularui.api.widget.Interactable;

import java.util.function.Consumer;

/** A button: the action runs on the client and then on the server ({@link ClickData#isRemote}). */
public class ButtonWidget extends Widget {

    private final IGuiTexture texture;
    private final Consumer<ClickData> action;

    public ButtonWidget(int x, int y, int width, int height, IGuiTexture texture, Consumer<ClickData> action) {
        super(x, y, width, height);
        this.texture = texture;
        this.action = action;
    }

    @Override
    public void drawInBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        Position at = getPosition();
        texture.draw(graphics, mouseX, mouseY, at.x, at.y, getSize().width, getSize().height);
        super.drawInBackground(graphics, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!isMouseOverElement(mouseX, mouseY)) return false;
        ClickData click = new ClickData(button, Interactable.hasShiftDown(), Interactable.hasControlDown(), true);
        writeClientAction(1, click::write);
        playButtonClickSound();
        action.accept(click);
        return true;
    }

    @Override
    public void handleClientAction(int id, RegistryFriendlyByteBuf buffer) {
        if (id == 1) action.accept(ClickData.read(buffer));
    }
}
