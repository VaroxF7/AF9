package com.ashfall.upscale.ui;

import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.UpscalerManager;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.EnumSet;
import java.util.Set;

/**
 * Registers the <b>Ashfall Upscale</b> section (AMD FidelityFX FSR 4/3.1 + NVIDIA DLSS SR)
 * inside Sodium 0.9.4+'s Video Settings screen.
 */
public final class AshfallUpscaleSodiumConfig implements ConfigEntryPoint {

    private static final Identifier ICON = Identifier.fromNamespaceAndPath("ashfall_upscale", "textures/gui/config-icon-mono.png");
    private static final int ASHFALL_CYAN_RGB = 0x38BDF8;

    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        StorageEventHandler saveHandler = () -> {
            if (UpscaleConfig.CLIENT_SPEC.isLoaded()) {
                UpscaleConfig.CLIENT_SPEC.save();
            }
            UpscalerManager.get().selectActiveBackend();
        };

        builder.registerOwnModOptions()
                .setName("Ashfall Upscale")
                .setVersion("0.1.0")
                .setIcon(ICON)
                .setColorTheme(builder.createColorTheme().setBaseThemeRGB(ASHFALL_CYAN_RGB))
                .addPage(builder.createOptionPage()
                        .setName(Component.literal("Upscaling"))
                        .addOptionGroup(builder.createOptionGroup()
                                .setName(Component.literal("Vulkan Upscaler"))
                                .addOption(builder.createEnumOption(id("upscale.backend"), UpscaleConfig.BackendPreference.class)
                                        .setName(Component.literal("Backend"))
                                        .setTooltip(v -> Component.literal("Selects AMD FidelityFX (FSR 4 ML / 3.1), NVIDIA DLSS, Vulkan Fallback, or Off. " + dlssStatus()))
                                        .setAllowedValuesProvider(state -> {
                                            Set<UpscaleConfig.BackendPreference> allowed = EnumSet.allOf(UpscaleConfig.BackendPreference.class);
                                            if (!UpscalerManager.get().isDlssVisible()) {
                                                allowed.remove(UpscaleConfig.BackendPreference.DLSS);
                                            }
                                            return allowed;
                                        })
                                        .setElementNameProvider(v -> Component.literal(v.label()))
                                        .setDefaultValue(UpscaleConfig.BackendPreference.AUTO)
                                        .setImpact(OptionImpact.HIGH)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setBackendPreference, UpscaleConfig::backendPreference))
                                .addOption(builder.createEnumOption(id("upscale.quality"), UpscaleQuality.class)
                                        .setName(Component.literal("Quality Preset"))
                                        .setTooltip(Component.literal("Internal world render resolution scale while keeping UI and HUD at native resolution."))
                                        .setElementNameProvider(v -> Component.literal(v.displayName()))
                                        .setDefaultValue(UpscaleQuality.QUALITY)
                                        .setImpact(OptionImpact.HIGH)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setQualityPreset, UpscaleConfig::qualityPreset))
                                .addOption(builder.createBooleanOption(id("upscale.fsr4_ml"))
                                        .setName(Component.literal("Use FSR 4 (ML)"))
                                        .setTooltip(Component.literal("Uses FSR 4 on GPUs that support it, such as the RX 9070 XT. FSR 4 is built into this mod: you do not need the FSR upgrade switch in AMD Software, and Minecraft does not have to be listed there. Off uses FSR 3.1."))
                                        .setDefaultValue(true)
                                        .setImpact(OptionImpact.LOW)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setFsrAllowMlUpgrade, UpscaleConfig::fsrAllowMlUpgrade)))
                        .addOptionGroup(builder.createOptionGroup()
                                .setName(Component.literal("Sharpening & Motion"))
                                .addOption(builder.createBooleanOption(id("upscale.rcas"))
                                        .setName(Component.literal("RCAS Sharpening"))
                                        .setTooltip(Component.literal("Robust Contrast-Adaptive Sharpening post-upscale pass."))
                                        .setDefaultValue(true)
                                        .setImpact(OptionImpact.LOW)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setEnableRcas, UpscaleConfig::enableRcas))
                                .addOption(builder.createIntegerOption(id("upscale.rcas_sharpness"))
                                        .setName(Component.literal("RCAS Sharpness"))
                                        .setTooltip(Component.literal("Sharpening intensity from 0% (soft) to 100% (crisp)."))
                                        .setRange(0, 100, 5)
                                        .setDefaultValue(35)
                                        .setValueFormatter(v -> Component.literal(v + "%"))
                                        .setImpact(OptionImpact.LOW)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(v -> UpscaleConfig.setRcasSharpness(v / 100.0f),
                                                () -> Math.round(UpscaleConfig.rcasSharpness() * 100.0f)))
                                .addOption(builder.createBooleanOption(id("upscale.reactive_mask"))
                                        .setName(Component.literal("Reactive Mask"))
                                        .setTooltip(Component.literal("Not connected yet, has no effect. FSR 4 does not need it."))
                                        .setDefaultValue(true)
                                        .setImpact(OptionImpact.LOW)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setEnableReactiveMask, UpscaleConfig::enableReactiveMask))
                                .addOption(builder.createBooleanOption(id("upscale.entity_velocity"))
                                        .setName(Component.literal("Entity Velocity Vectors"))
                                        .setTooltip(Component.literal("Tracks moving mobs, players, and projectiles for cleaner motion vectors."))
                                        .setDefaultValue(true)
                                        .setImpact(OptionImpact.LOW)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setEnableEntityVelocity, UpscaleConfig::enableEntityVelocity)))
                        .addOptionGroup(builder.createOptionGroup()
                                .setName(Component.literal("Diagnostics"))
                                .addOption(builder.createBooleanOption(id("upscale.hud_diagnostics"))
                                        .setName(Component.literal("Show Telemetry HUD"))
                                        .setTooltip(Component.literal("Always display active upscaler backend, internal resolution, and frame time on the HUD."))
                                        .setDefaultValue(false)
                                        .setImpact(OptionImpact.LOW)
                                        .setStorageHandler(saveHandler)
                                        .setBinding(UpscaleConfig::setShowHudDiagnostics, UpscaleConfig::showHudDiagnostics))));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("ashfall_upscale", path);
    }

    private static String dlssStatus() {
        StreamlineVulkanBootstrap streamline = StreamlineVulkanBootstrap.get();
        return streamline.ownsPresent() ? "DLSS is available." : "DLSS is not available: " + streamline.status() + ".";
    }
}
