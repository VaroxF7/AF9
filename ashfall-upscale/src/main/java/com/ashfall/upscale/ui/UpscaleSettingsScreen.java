package com.ashfall.upscale.ui;

import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.UpscalerManager;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Ashfall Vulkan Upscaler Settings screen built on Minecraft 26.4 {@link GuiGraphicsExtractor}
 * and {@link Screen#extractRenderState(GuiGraphicsExtractor)}.
 *
 * <p>Cleanly hides NVIDIA DLSS options when running on non-NVIDIA GPUs (AMD RX 9070 XT, Intel, MoltenVK)
 * and displays live {@code renderW x renderH -> displayW x displayH} resolution previews.
 */
public final class UpscaleSettingsScreen extends Screen {

    private static final int BUTTON_WIDTH = 240;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_SPACING = 24;

    private final Screen parent;
    private final Options options;

    private Button backendButton;
    private Button qualityButton;
    private Button rcasToggleButton;
    private SharpnessSlider sharpnessSlider;
    private Button reactiveToggleButton;
    private Button entityVelToggleButton;
    private Button fsrMlToggleButton;
    private Button diagnosticsToggleButton;

    public UpscaleSettingsScreen(Screen parent, Options options) {
        super(Component.translatable("ashfall_upscale.screen.title"));
        this.parent = parent;
        this.options = options;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int left = centerX - BUTTON_WIDTH / 2;
        int y = 44;

        UpscalerManager manager = UpscalerManager.get();

        this.backendButton = Button.builder(backendLabel(), btn -> {
            UpscaleConfig.BackendPreference next = UpscaleConfig.backendPreference().next(manager.isDlssVisible());
            UpscaleConfig.setBackendPreference(next);
            manager.selectActiveBackend();
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.backendButton);
        y += ROW_SPACING;

        this.qualityButton = Button.builder(qualityLabel(), btn -> {
            UpscaleQuality next = UpscaleConfig.qualityPreset().next();
            UpscaleConfig.setQualityPreset(next);
            if (this.minecraft != null) {
                manager.onWindowResize(this.minecraft.getWindow().getWidth(), this.minecraft.getWindow().getHeight());
            }
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.qualityButton);
        y += ROW_SPACING;

        this.rcasToggleButton = Button.builder(rcasToggleLabel(), btn -> {
            UpscaleConfig.setEnableRcas(!UpscaleConfig.enableRcas());
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.rcasToggleButton);
        y += ROW_SPACING;

        this.sharpnessSlider = new SharpnessSlider(left, y, BUTTON_WIDTH, BUTTON_HEIGHT, UpscaleConfig.rcasSharpness());
        this.sharpnessSlider.active = UpscaleConfig.enableRcas();
        addRenderableWidget(this.sharpnessSlider);
        y += ROW_SPACING;

        this.reactiveToggleButton = Button.builder(reactiveLabel(), btn -> {
            UpscaleConfig.setEnableReactiveMask(!UpscaleConfig.enableReactiveMask());
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.reactiveToggleButton);
        y += ROW_SPACING;

        this.entityVelToggleButton = Button.builder(entityVelocityLabel(), btn -> {
            UpscaleConfig.setEnableEntityVelocity(!UpscaleConfig.enableEntityVelocity());
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.entityVelToggleButton);
        y += ROW_SPACING;

        this.fsrMlToggleButton = Button.builder(fsrMlLabel(), btn -> {
            UpscaleConfig.setFsrAllowMlUpgrade(!UpscaleConfig.fsrAllowMlUpgrade());
            manager.probeAllBackends();
            manager.selectActiveBackend();
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.fsrMlToggleButton);
        y += ROW_SPACING;

        this.diagnosticsToggleButton = Button.builder(diagnosticsLabel(), btn -> {
            UpscaleConfig.setShowHudDiagnostics(!UpscaleConfig.showHudDiagnostics());
            refreshLabels();
        }).bounds(left, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        addRenderableWidget(this.diagnosticsToggleButton);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, btn -> this.onClose())
                .bounds(centerX - 100, this.height - 28, 200, BUTTON_HEIGHT)
                .build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);

        graphics.centeredText(this.font, this.title, this.width / 2, 14, 0xFFFFFFFF);

        UpscalerManager.DiagnosticsSnapshot snap = UpscalerManager.get().diagnosticsSnapshot();
        int dispW = snap.displayWidth() > 0 ? snap.displayWidth()
                : (this.minecraft != null ? this.minecraft.getWindow().getWidth() : 1920);
        int dispH = snap.displayHeight() > 0 ? snap.displayHeight()
                : (this.minecraft != null ? this.minecraft.getWindow().getHeight() : 1080);
        UpscaleQuality.RenderResolution preview = UpscaleConfig.backendPreference() == UpscaleConfig.BackendPreference.OFF
                ? new UpscaleQuality.RenderResolution(dispW, dispH)
                : UpscaleConfig.qualityPreset().computeRenderResolution(dispW, dispH);

        String subtitle = String.format(
                "Active: %s  |  World: %dx%d -> UI/Display: %dx%d (%d%%)",
                snap.backend().label(),
                preview.width(), preview.height(),
                dispW, dispH,
                UpscaleConfig.backendPreference() == UpscaleConfig.BackendPreference.OFF
                        ? 100 : UpscaleConfig.qualityPreset().renderScalePercent()
        );
        graphics.centeredText(this.font, subtitle, this.width / 2, 28, 0xFFB8E2FF);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private void refreshLabels() {
        if (backendButton != null) backendButton.setMessage(backendLabel());
        if (qualityButton != null) qualityButton.setMessage(qualityLabel());
        if (rcasToggleButton != null) rcasToggleButton.setMessage(rcasToggleLabel());
        if (sharpnessSlider != null) sharpnessSlider.active = UpscaleConfig.enableRcas();
        if (reactiveToggleButton != null) reactiveToggleButton.setMessage(reactiveLabel());
        if (entityVelToggleButton != null) entityVelToggleButton.setMessage(entityVelocityLabel());
        if (fsrMlToggleButton != null) fsrMlToggleButton.setMessage(fsrMlLabel());
        if (diagnosticsToggleButton != null) diagnosticsToggleButton.setMessage(diagnosticsLabel());
    }

    private static Component backendLabel() {
        return Component.literal("Backend: " + UpscaleConfig.backendPreference().label());
    }

    private static Component qualityLabel() {
        return Component.literal("Quality: " + UpscaleConfig.qualityPreset().displayName());
    }

    private static Component rcasToggleLabel() {
        return Component.literal("RCAS Sharpening: " + (UpscaleConfig.enableRcas() ? "ON" : "OFF"));
    }

    private static Component reactiveLabel() {
        return Component.literal("Reactive Mask: " + (UpscaleConfig.enableReactiveMask() ? "ON" : "OFF"));
    }

    private static Component entityVelocityLabel() {
        return Component.literal("Entity Velocity Tracking: " + (UpscaleConfig.enableEntityVelocity() ? "ON" : "OFF"));
    }

    private static Component fsrMlLabel() {
        return Component.literal("FSR 4 ML Upgrade: " + (UpscaleConfig.fsrAllowMlUpgrade() ? "ON" : "OFF"));
    }

    private static Component diagnosticsLabel() {
        return Component.literal("HUD Diagnostics Overlay: " + (UpscaleConfig.showHudDiagnostics() ? "ON" : "OFF"));
    }

    private static final class SharpnessSlider extends AbstractSliderButton {

        SharpnessSlider(int x, int y, int width, int height, float initialSharpness) {
            super(x, y, width, height, Component.empty(), Math.max(0.0, Math.min(1.0, initialSharpness)));
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int pct = (int) Math.round(this.value * 100.0);
            this.setMessage(Component.literal("RCAS Sharpness: " + pct + "%"));
        }

        @Override
        protected void applyValue() {
            UpscaleConfig.setRcasSharpness((float) this.value);
        }
    }
}
