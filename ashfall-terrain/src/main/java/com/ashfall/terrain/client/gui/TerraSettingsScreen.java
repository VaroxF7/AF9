package com.ashfall.terrain.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Full-screen Terra Settings Screen (GT:NH 2.9 options).
 * Registered as Terra's Forge ConfigScreenFactory and also accessible via {@link com.ashfall.terrain.client.TerraClientApi#createSettingsScreen(Screen)}.
 */
public class TerraSettingsScreen extends Screen {

    private final Screen parent;
    private TerraSettingsPanel panel;

    public TerraSettingsScreen(Screen parent) {
        super(Component.literal("Terra — GT:NH 2.9 Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int panelX = Math.max(16, (this.width - 560) / 2);
        int panelW = Math.min(560, this.width - 32);
        int panelY = 34;
        int panelH = this.height - 76;

        if (this.panel == null) {
            this.panel = new TerraSettingsPanel(panelX, panelY, panelW, panelH);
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

        addRenderableWidget(Button.builder(Component.literal("Reset GT:NH 2.9").withStyle(ChatFormatting.GOLD),
                        btn -> panel.resetAllToDefaults())
                .bounds(startX + (btnW + gap), footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(startX + (btnW + gap) * 2, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Save & Done").withStyle(ChatFormatting.GREEN), btn -> {
            panel.saveToConfig();
            if (this.minecraft != null) {
                this.minecraft.setScreen(parent);
            }
        }).bounds(startX + (btnW + gap) * 3, footerY, btnW, 20).build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (panel != null && panel.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        g.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
        if (panel != null) {
            panel.render(g, mouseX, mouseY);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }
}
