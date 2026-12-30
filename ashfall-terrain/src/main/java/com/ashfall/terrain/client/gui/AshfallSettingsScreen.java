package com.ashfall.terrain.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Full-screen Ashfall Terrain Settings Screen migrated to Minecraft 26.4 {@link GuiGraphicsExtractor}
 * and {@link Screen#extractRenderState}.
 */
public class AshfallSettingsScreen extends Screen {

    private final Screen parent;
    private AshfallSettingsPanel panel;

    public AshfallSettingsScreen(Screen parent) {
        super(Component.literal("Ashfall Terrain — Worldgen Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int panelX = Math.max(16, (this.width - 560) / 2);
        int panelW = Math.min(560, this.width - 32);
        int panelY = 34;
        int panelH = this.height - 76;

        if (this.panel == null) {
            this.panel = new AshfallSettingsPanel(panelX, panelY, panelW, panelH);
        } else {
            this.panel.setBounds(panelX, panelY, panelW, panelH);
        }
        this.panel.mount(this, this::addRenderableWidget, this::removeWidget);

        int footerY = this.height - 30;
        int btnW = 115;
        int gap = 8;
        int totalW = btnW * 4 + gap * 3;
        int startX = (this.width - totalW) / 2;

        addRenderableWidget(Button.builder(Component.literal("Reset Category"), btn -> panel.resetCategory())
                .bounds(startX, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Reset Defaults").withStyle(ChatFormatting.GOLD),
                        btn -> panel.resetAllToDefaults())
                .bounds(startX + (btnW + gap), footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(startX + (btnW + gap) * 2, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Save & Done").withStyle(ChatFormatting.GREEN), btn -> {
            panel.saveToConfig();
            if (this.minecraft != null) {
                this.minecraft.setScreenAndShow(parent);
            }
        }).bounds(startX + (btnW + gap) * 3, footerY, btnW, 20).build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (panel != null && panel.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        if (panel != null) {
            panel.extractRenderState(graphics, graphics.mouseX(), graphics.mouseY());
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
