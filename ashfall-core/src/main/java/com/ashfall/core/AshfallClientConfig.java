package com.ashfall.core;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.awt.Color;
import java.util.List;

/**
 * Ashfall Core settings that only concern the player's own screen, {@code config/ashfall-client.toml}.
 */
public final class AshfallClientConfig {

    public static final ModConfigSpec SPEC;

    /** Whether the world behind an open screen is blurred. */
    public static final ModConfigSpec.BooleanValue BLUR;
    /** Blur strength: pixels to each side. */
    public static final ModConfigSpec.IntValue BLUR_RADIUS;
    /** Milliseconds until the blur is at full strength after a screen opened, and gone after it closed. */
    public static final ModConfigSpec.IntValue BLUR_FADE_IN;
    public static final ModConfigSpec.IntValue BLUR_FADE_OUT;
    public static final ModConfigSpec.BooleanValue BLUR_EASE;
    /** The shade over the blurred world, from the top of the screen to the bottom. */
    public static final ModConfigSpec.ConfigValue<String> BLUR_TOP_COLOR;
    public static final ModConfigSpec.IntValue BLUR_TOP_ALPHA;
    public static final ModConfigSpec.ConfigValue<String> BLUR_BOTTOM_COLOR;
    public static final ModConfigSpec.IntValue BLUR_BOTTOM_ALPHA;
    /** Screens that are not blurred: beginnings of class names. */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BLUR_EXCLUDED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The blurred world behind open screens (was the Blur mod).").push("menuBlur");
        BLUR = builder.comment("Blur the world behind open screens.").define("enabled", true);
        BLUR_RADIUS = builder.comment("Strength of the blur.").defineInRange("radius", 8, 0, 100);
        BLUR_FADE_IN = builder.comment("Milliseconds the blur takes to appear.").defineInRange("fadeInMillis", 200, 0, 5000);
        BLUR_FADE_OUT = builder.comment("Milliseconds the blur takes to go away.").defineInRange("fadeOutMillis", 200, 0, 5000);
        BLUR_EASE = builder.comment("Fade fast at first and slower towards the end.").define("ease", true);
        BLUR_TOP_COLOR = builder.comment("Colour and opacity (0 to 255) of the shade over the world, at the top of the screen.")
                .define("topColor", "#000000", AshfallClientConfig::isColor);
        BLUR_TOP_ALPHA = builder.defineInRange("topAlpha", 75, 0, 255);
        BLUR_BOTTOM_COLOR = builder.comment("The same at the bottom of the screen.")
                .define("bottomColor", "#000000", AshfallClientConfig::isColor);
        BLUR_BOTTOM_ALPHA = builder.defineInRange("bottomAlpha", 75, 0, 255);
        BLUR_EXCLUDED = builder.comment("Screens that are not blurred: class names, or how they begin.")
                .defineListAllowEmpty("excluded", List.of(
                        "net.minecraft.client.gui.screens.ChatScreen",
                        "com.replaymod.lib.de.johni0702.minecraft.gui.container.AbstractGuiOverlay$UserInputGuiScreen",
                        "ai.arcblroth.projectInception.client.InceptionInterfaceScreen",
                        "net.optifine.gui.GuiChatOF",
                        "baritone.",
                        "io.github.darkkronicle.advancedchatcore.chat.AdvancedChatScreen",
                        "net.coderbot.iris.gui.screen.ShaderPackScreen",
                        "eu.midnightdust.midnightcontrols.client.gui.TouchscreenOverlay"), o -> o instanceof String);
        builder.pop();
        SPEC = builder.build();
    }

    private AshfallClientConfig() {}

    private static boolean isColor(Object value) {
        try {
            Color.decode((String) value);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
