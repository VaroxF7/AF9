package com.ashfall.upscale;

import com.ashfall.upscale.pipeline.UpscaleQuality;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client configuration for Ashfall Upscale (NeoForge 26.4 {@link ModConfigSpec} + live runtime state).
 */
public final class UpscaleConfig {

    public enum BackendPreference {
        AUTO("Auto (Best Available)"),
        FSR("AMD FidelityFX (FSR 4 / 3.1)"),
        DLSS("NVIDIA Streamline (DLSS)"),
        FALLBACK("Pure Vulkan Fallback"),
        OFF("Off (Native Resolution)");

        private final String label;

        BackendPreference(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public BackendPreference next(boolean dlssVisible) {
            BackendPreference[] vals = values();
            int idx = ordinal();
            for (int i = 0; i < vals.length; i++) {
                idx = (idx + 1) % vals.length;
                if (vals[idx] == DLSS && !dlssVisible) {
                    continue;
                }
                return vals[idx];
            }
            return AUTO;
        }
    }

    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec.EnumValue<BackendPreference> BACKEND_PREFERENCE;
    public static final ModConfigSpec.EnumValue<UpscaleQuality> QUALITY_PRESET;
    public static final ModConfigSpec.BooleanValue ENABLE_RCAS;
    public static final ModConfigSpec.DoubleValue RCAS_SHARPNESS;
    public static final ModConfigSpec.BooleanValue SHOW_HUD_DIAGNOSTICS;
    public static final ModConfigSpec.BooleanValue ENABLE_REACTIVE_MASK;
    public static final ModConfigSpec.BooleanValue ENABLE_ENTITY_VELOCITY;
    public static final ModConfigSpec.BooleanValue FSR_ALLOW_ML_UPGRADE;

    // Live runtime mirrors (also usable in headless JUnit tests without ModConfigSpec baked)
    private static volatile BackendPreference liveBackend = BackendPreference.AUTO;
    private static volatile UpscaleQuality liveQuality = UpscaleQuality.QUALITY;
    private static volatile boolean liveEnableRcas = true;
    private static volatile float liveRcasSharpness = 0.35f;
    private static volatile boolean liveShowHudDiagnostics = false;
    private static volatile boolean liveEnableReactiveMask = true;
    private static volatile boolean liveEnableEntityVelocity = true;
    private static volatile boolean liveFsrAllowMlUpgrade = true;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("upscaler");
        BACKEND_PREFERENCE = b
                .comment("Upscaler backend selection. AUTO picks DLSS SR on RTX, FSR 4 ML / FSR 3.1 on AMD & universal GPUs, or Pure Vulkan Fallback.")
                .defineEnum("backend", BackendPreference.AUTO);
        QUALITY_PRESET = b
                .comment("Render resolution preset: NATIVE_AA (100%), QUALITY (67%), BALANCED (59%), PERFORMANCE (50%), ULTRA_PERFORMANCE (33%).")
                .defineEnum("quality", UpscaleQuality.QUALITY);
        ENABLE_RCAS = b
                .comment("Enable Robust Contrast-Adaptive Sharpening (RCAS) post-upscale pass.")
                .define("enableRcas", true);
        RCAS_SHARPNESS = b
                .comment("RCAS sharpness strength in [0.0, 1.0].")
                .defineInRange("rcasSharpness", 0.35, 0.0, 1.0);
        SHOW_HUD_DIAGNOSTICS = b
                .comment("Always display Ashfall Upscale telemetry overlay on HUD (also shown automatically on F3 debug screen).")
                .define("showHudDiagnostics", false);
        ENABLE_REACTIVE_MASK = b
                .comment("Generate R8_UNORM reactive mask for water, translucents, foliage, and particles to eliminate ghosting.")
                .define("enableReactiveMask", true);
        ENABLE_ENTITY_VELOCITY = b
                .comment("Track moving mobs, players, and projectiles in EntityVelocityTracker for accurate dynamic motion vectors.")
                .define("enableEntityVelocity", true);
        FSR_ALLOW_ML_UPGRADE = b
                .comment("Allow AMD FidelityFX SDK 2.x driver-signed upgrade to FSR 4 ML on RDNA 4 GPUs (e.g. RX 9070 XT).")
                .define("fsrAllowMlUpgrade", true);
        b.pop();
        CLIENT_SPEC = b.build();
    }

    private UpscaleConfig() {
    }

    public static void syncFromSpec() {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        try {
            liveBackend = BACKEND_PREFERENCE.get();
            liveQuality = QUALITY_PRESET.get();
            liveEnableRcas = ENABLE_RCAS.get();
            liveRcasSharpness = (float) Math.max(0.0, Math.min(1.0, RCAS_SHARPNESS.get()));
            liveShowHudDiagnostics = SHOW_HUD_DIAGNOSTICS.get();
            liveEnableReactiveMask = ENABLE_REACTIVE_MASK.get();
            liveEnableEntityVelocity = ENABLE_ENTITY_VELOCITY.get();
            liveFsrAllowMlUpgrade = FSR_ALLOW_ML_UPGRADE.get();
        } catch (IllegalStateException | NullPointerException ignored) {
            // Spec not yet loaded during early startup/tests
        }
    }

    public static BackendPreference backendPreference() {
        return liveBackend;
    }

    public static void setBackendPreference(BackendPreference pref) {
        liveBackend = pref == null ? BackendPreference.AUTO : pref;
        if (CLIENT_SPEC.isLoaded()) {
            BACKEND_PREFERENCE.set(liveBackend);
        }
    }

    public static UpscaleQuality qualityPreset() {
        return liveQuality;
    }

    public static void setQualityPreset(UpscaleQuality quality) {
        liveQuality = quality == null ? UpscaleQuality.QUALITY : quality;
        if (CLIENT_SPEC.isLoaded()) {
            QUALITY_PRESET.set(liveQuality);
        }
    }

    public static boolean enableRcas() {
        return liveEnableRcas;
    }

    public static void setEnableRcas(boolean enabled) {
        liveEnableRcas = enabled;
        if (CLIENT_SPEC.isLoaded()) {
            ENABLE_RCAS.set(enabled);
        }
    }

    public static float rcasSharpness() {
        return liveRcasSharpness;
    }

    public static void setRcasSharpness(float sharpness) {
        liveRcasSharpness = Math.max(0.0f, Math.min(1.0f, sharpness));
        if (CLIENT_SPEC.isLoaded()) {
            RCAS_SHARPNESS.set((double) liveRcasSharpness);
        }
    }

    public static boolean showHudDiagnostics() {
        return liveShowHudDiagnostics;
    }

    public static void setShowHudDiagnostics(boolean show) {
        liveShowHudDiagnostics = show;
        if (CLIENT_SPEC.isLoaded()) {
            SHOW_HUD_DIAGNOSTICS.set(show);
        }
    }

    public static boolean enableReactiveMask() {
        return liveEnableReactiveMask;
    }

    public static void setEnableReactiveMask(boolean enable) {
        liveEnableReactiveMask = enable;
        if (CLIENT_SPEC.isLoaded()) {
            ENABLE_REACTIVE_MASK.set(enable);
        }
    }

    public static boolean enableEntityVelocity() {
        return liveEnableEntityVelocity;
    }

    public static void setEnableEntityVelocity(boolean enable) {
        liveEnableEntityVelocity = enable;
        if (CLIENT_SPEC.isLoaded()) {
            ENABLE_ENTITY_VELOCITY.set(enable);
        }
    }

    public static boolean fsrAllowMlUpgrade() {
        return liveFsrAllowMlUpgrade;
    }

    public static void setFsrAllowMlUpgrade(boolean allow) {
        liveFsrAllowMlUpgrade = allow;
        if (CLIENT_SPEC.isLoaded()) {
            FSR_ALLOW_ML_UPGRADE.set(allow);
        }
    }
}
