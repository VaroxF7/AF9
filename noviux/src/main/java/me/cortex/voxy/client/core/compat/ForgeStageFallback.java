package me.cortex.voxy.client.core.compat;

import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.forge.IrisTerrainPass;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Fallback LOD draw hook at Forge's AFTER_CUTOUT_BLOCKS stage when Embeddium's DefaultChunkRenderer
 * did not run this frame (e.g., Embeddium absent or replaced by another chunk renderer mod).
 */
public final class ForgeStageFallback {
    private static boolean loggedFallback;

    private ForgeStageFallback() {}

    public static void onAfterCutoutBlocks(RenderLevelStageEvent event) {
        if (IrisTerrainPass.drawnThisFrame() || IrisUtil.irisShadowActive()) {
            return;
        }
        if (!loggedFallback) {
            loggedFallback = true;
            Logger.info("Noviux ForgeStageFallback: drawing LOD via AFTER_CUTOUT_BLOCKS (Embeddium hook did not fire)");
        }
        Matrix4f proj = new Matrix4f(event.getProjectionMatrix());
        Matrix4f mv = new Matrix4f(event.getPoseStack().last().pose());
        IrisTerrainPass.onFallbackCutoutPass(proj, mv);
    }
}
