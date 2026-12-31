package com.ashfall.upscale;

import com.ashfall.upscale.pipeline.WorldUpscaler;
import com.ashfall.upscale.pipeline.UpscalerManager;
import com.ashfall.upscale.ui.UpscaleDiagnosticsOverlay;
import com.ashfall.upscale.ui.UpscaleSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Ashfall Upscale — Unified Vulkan Upscaler HAL for Minecraft 26.4 NeoForge.
 *
 * <p>Supports Phase A (AMD FidelityFX SDK 2.x Vulkan: FSR 3.1 + FSR 4 ML + clean-room
 * SPIR-V compute fallback) and Phase B (NVIDIA Streamline Vulkan: DLSS Super Resolution / DLAA)
 * via Java 25 FFM ({@code java.lang.foreign.*}).
 */
@Mod(value = AshfallUpscaleMod.MOD_ID, dist = Dist.CLIENT)
public final class AshfallUpscaleMod {

    public static final String MOD_ID = "ashfall_upscale";
    private static final Identifier DIAGNOSTICS_HUD_ID = Identifier.fromNamespaceAndPath(MOD_ID, "diagnostics");

    private ClientLevel lastObservedLevel;

    public AshfallUpscaleMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, UpscaleConfig.CLIENT_SPEC);
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class,
                (container, parent) -> new UpscaleSettingsScreen(parent, Minecraft.getInstance().options)
        );

        modEventBus.addListener(this::onConfigLoading);
        modEventBus.addListener(this::onConfigReloading);
        modEventBus.addListener(this::onRegisterHudLayers);
        modEventBus.addListener(this::onRegisterRenderPipelines);

        NeoForge.EVENT_BUS.addListener(this::onClientTick);
    }

    private void onConfigLoading(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == UpscaleConfig.CLIENT_SPEC) {
            UpscaleConfig.syncFromSpec();
            UpscalerManager.get().requestReconfigure();
        }
    }

    private void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == UpscaleConfig.CLIENT_SPEC) {
            UpscaleConfig.syncFromSpec();
            UpscalerManager.get().requestReconfigure();
        }
    }

    private void onRegisterHudLayers(RegisterHudLayersEvent event) {
        event.registerAboveAll(DIAGNOSTICS_HUD_ID, UpscaleDiagnosticsOverlay::render);
    }

    private void onRegisterRenderPipelines(RegisterRenderPipelinesEvent event) {
        event.registerStaticPipeline(WorldUpscaler.RESAMPLE_DEPTH, RenderPassLayouts.DEPTH_ONLY);
    }

    private void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        UpscalerManager manager = UpscalerManager.get();
        if (level != lastObservedLevel) {
            lastObservedLevel = level;
            manager.entityVelocityTracker().clear();
            manager.requestCameraReset();
        }
    }
}
