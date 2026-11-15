package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;

/**
 * Smooth fade between vanilla chunks and LOD (no shader pack, Embeddium terrain shaders only).
 * In a band at the outer edge of the vanilla render distance the LOD is drawn there too (the sections in the band are not masked and the
 * LOD no longer hides behind the vanilla depth, see setup_stencil_depth.frag) and is alpha blended over the vanilla terrain with a smooth weight that rises from 0 at the
 * start of the band to 1 at the render distance (blit_texture_depth_cutout.frag, second pass), so the vanilla terrain colour fades smoothly into the LOD colour. No dithering. Cosmetic, client only. With a shader pack Iris draws the terrain with
 * its own programs: no fade there (the hard seam stays, as before).
 */
public final class SeamFade {
    private SeamFade() {}

    /** state of the previous frame (the vanilla passes of a frame run before the LOD hook of that frame) */
    public static volatile boolean active;
    public static volatile float start, end;
    public static volatile double camX, camZ;
    private static long lastUpdateFrame = -100;

    private static boolean fresh() {
        //update() only runs when the LOD was drawn: after the LOD stopped drawing (underwater, error) the fade must stop at once, there would be nothing under the dissolved terrain
        return NoviuxClouds.frame() - lastUpdateFrame <= 1;
    }

    /** once per frame, from the LOD hook */
    public static void update(Minecraft mc, double cx, double cz) {
        boolean on = false /* removed on Janne's request 2026-11-14 */ && VoxyConfig.CONFIG.isRenderingEnabled() && VisibleSections.active
                && !ClientHooks.NO_MASK && !ClientHooks.NO_LOD
                && !me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled()
                && mc.level != null && mc.gameRenderer != null
                && mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.NONE;
        camX = cx;
        camZ = cz;
        lastUpdateFrame = NoviuxClouds.frame();
        if (!on) {
            active = false;
            return;
        }
        float rdBlocks = mc.options.getEffectiveRenderDistance() * 16f;
        float width = Math.max(1, Math.min(8, VoxyConfig.CONFIG.seamFadeChunks)) * 16f;
        end = rdBlocks;
        start = Math.max(32f, rdBlocks - width);
        active = rdBlocks >= 64f;
    }

    /** true if the LOD should not be masked (it is drawn under the dissolving vanilla terrain) for a section at this chunk position */
    public static boolean inBand(int chunkX, int chunkZ) {
        if (!active || !fresh()) return false;
        double dx = (chunkX * 16.0 + 8.0) - camX, dz = (chunkZ * 16.0 + 8.0) - camZ;
        //a section can reach 11 blocks closer to the camera than its centre
        return Math.sqrt(dx * dx + dz * dz) > start - 12.0;
    }

    /** true when this frame's LOD blit should do the colour blend in the band */
    public static boolean blitActive() {
        return active && fresh();
    }
}
