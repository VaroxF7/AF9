package com.ashfall.core.client.blur;

import com.ashfall.core.AshfallClientConfig;
import com.ashfall.core.AshfallCore;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

import java.awt.Color;
import java.io.IOException;

/**
 * Blurs the world behind an open screen and fades the blur in and out. Ported from the Blur mod by tterrag (MIT, licenses/Blur-MIT.txt), which needed the
 * Satin library for its shader; here Minecraft's own post passes draw it ({@link BlurPasses}).
 * <p>
 * {@link #afterWorld} runs once a frame between the world and the GUI (MenuBlurMixin). It also notices when another screen is open than in the frame before.
 */
public final class MenuBlur {

    private MenuBlur() {}

    private static Screen lastScreen;
    /** When the current fade began (epoch millis): 0 = nothing to draw, -1 = an excluded screen is open. */
    private static long start;
    /** Whether the next blurred screen fades in: false while going from one blurred screen to another. */
    private static boolean fadeNext = true;
    /** The last blurred screen drew a background: only then the shade fades out after it closed. */
    private static boolean hadBackground;
    private static boolean lastWasBlurred;

    private static BlurPasses passes;
    private static boolean broken;

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            // resource packs may bring their own version of the shader: load it again when it is needed next
            if (passes != null) passes.close();
            passes = null;
            broken = false;
        }));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.BackgroundRendered event) -> hadBackground = true);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, MenuBlur::fadeOutShade);
    }

    /** The world of this frame is drawn, the GUI is not. */
    public static void afterWorld(float partialTick) {
        if (!AshfallClientConfig.BLUR.get()) {
            start = 0L;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != lastScreen) {
            lastScreen = mc.screen;
            onScreenChange(mc.screen);
        }
        if (start <= 0L) return;
        float progress = progress(mc.screen != null);
        if (broken) return;
        try {
            if (passes == null) passes = new BlurPasses(mc.getResourceManager(), mc.getMainRenderTarget());
        } catch (IOException | RuntimeException e) {
            broken = true;
            AshfallCore.LOGGER.error("The blur behind screens could not be loaded", e);
            return;
        }
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        passes.draw(partialTick, AshfallClientConfig.BLUR_RADIUS.get(), progress);
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.disableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
    }

    private static void onScreenChange(Screen screen) {
        if (screen != null && !isExcluded(screen)) {
            hadBackground = false;
            if (fadeNext) start = System.currentTimeMillis();
            fadeNext = false;
            lastWasBlurred = true;
        } else if (screen == null && lastWasBlurred && AshfallClientConfig.BLUR_FADE_OUT.get() > 0) {
            start = System.currentTimeMillis();
            fadeNext = true;
        } else {
            hadBackground = false;
            start = -1L;
            fadeNext = true;
            lastWasBlurred = false;
        }
    }

    private static boolean isExcluded(Screen screen) {
        String name = screen.getClass().getName();
        for (String excluded : AshfallClientConfig.BLUR_EXCLUDED.get()) {
            if (name.startsWith(excluded)) return true;
        }
        return false;
    }

    /** The shade of the screen that just closed goes away together with its blur. */
    private static void fadeOutShade(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.level == null || start <= 0L || !lastWasBlurred || !hadBackground) return;
        event.getGuiGraphics().fillGradient(0, 0, event.getWindow().getGuiScaledWidth(), event.getWindow().getGuiScaledHeight(), shade(false, false), shade(true, false));
    }

    /** 0 to 1: how far the fade is. The end of a fade out also ends the drawing. */
    private static float progress(boolean fadeIn) {
        long elapsed = System.currentTimeMillis() - start;
        int duration = fadeIn ? AshfallClientConfig.BLUR_FADE_IN.get() : AshfallClientConfig.BLUR_FADE_OUT.get();
        float x = duration <= 0 ? 1.0F : Math.min((float) elapsed / duration, 1.0F);
        if (!fadeIn) x = Math.max(1.0F - x, 0.0F);
        if (AshfallClientConfig.BLUR_EASE.get()) x *= 2.0F - x;
        if (!fadeIn && x <= 0.0F) {
            start = 0L;
            hadBackground = false;
        }
        return x;
    }

    /** The shade an open screen puts over the world, in place of vanilla's (MenuBackgroundMixin). */
    public static int shade(boolean bottom, int vanilla) {
        return AshfallClientConfig.BLUR.get() ? shade(bottom, true) : vanilla;
    }

    /** ARGB of the shade over the world at the top or the bottom of the screen. */
    private static int shade(boolean bottom, boolean fadeIn) {
        int rgb = Color.decode(bottom ? AshfallClientConfig.BLUR_BOTTOM_COLOR.get() : AshfallClientConfig.BLUR_TOP_COLOR.get()).getRGB();
        int alpha = bottom ? AshfallClientConfig.BLUR_BOTTOM_ALPHA.get() : AshfallClientConfig.BLUR_TOP_ALPHA.get();
        float progress = progress(fadeIn);
        return (int) (alpha * progress) << 24 | (int) ((rgb >> 16 & 0xFF) * progress) << 16 | (int) ((rgb >> 8 & 0xFF) * progress) << 8 | (int) ((rgb & 0xFF) * progress);
    }
}
