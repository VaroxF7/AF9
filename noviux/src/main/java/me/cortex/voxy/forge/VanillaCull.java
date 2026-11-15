package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;

/**
 * Local port: LOD sections that lie completely inside the area where vanilla terrain is drawn are skipped when the LOD draw commands are built
 * (cmdgen.comp, uniform 20). Upstream Voxy draws them and hides them pixel by pixel under the vanilla terrain, which still costs all of their
 * vertex work, and the sections closest to the camera are the most detailed ones. Nothing visible changes: those pixels are vanilla terrain.
 * <p>
 * The radius (blocks, around the camera, xz) only covers chunk columns that are loaded and old enough for Embeddium to have built them
 * (ClientHooks.MASK_AFTER_TICKS, the same rule as the section mask): it stops just before the nearest column that is not ready yet, so freshly
 * loaded or still building terrain keeps its LOD and no hole can open while flying. -Dnoviux.vanillaCull=false switches it off.
 */
public final class VanillaCull {
    private VanillaCull() {}

    private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("noviux.vanillaCull", "true"));

    private static long lastFrameNanos;
    private static float cachedRadius;
    private static boolean logged;

    /** radius in blocks for this frame, 0 = no culling */
    public static float radiusBlocks() {
        if (!ENABLED || ClientHooks.NO_MASK) return 0f;
        long now = System.nanoTime();
        if (now - lastFrameNanos < 2_000_000L) return cachedRadius;//once per frame is enough (the command generation runs once per frame)
        lastFrameNanos = now;
        cachedRadius = compute();
        if (!logged && cachedRadius > 0) {
            logged = true;
            Logger.info("noviux: vanilla cull active, LOD sections fully inside " + (int) cachedRadius + " blocks of the camera (loaded, built vanilla terrain) are not drawn");
        }
        return cachedRadius;
    }

    private static float compute() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null) return 0f;
        if (!VoxyConfig.CONFIG.isRenderingEnabled()) return 0f;
        var cam = mc.gameRenderer.getMainCamera().getPosition();
        //one chunk inside the render distance: the outermost ring is not always drawn by Embeddium
        int rd = mc.options.getEffectiveRenderDistance() - 1;
        if (rd < 2) return 0f;
        double maxR = rd * 16.0;
        //high above the ground Embeddium stops drawing the terrain far below (its distance culling counts the vertical distance too) while those columns are still loaded and
        // "ready": culling their LOD here left a hole with the sky showing through. Past this height the cull is off and the exact section mask (VisibleSections) decides alone.
        int surface = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, (int) Math.floor(cam.x), (int) Math.floor(cam.z));
        if (cam.y - surface > maxR - 48.0) return 0f;
        int ccx = (int) Math.floor(cam.x) >> 4, ccz = (int) Math.floor(cam.z) >> 4;
        long nowTick = mc.level.getGameTime();
        double r = maxR;
        for (int x = ccx - rd - 1; x <= ccx + rd + 1; x++) {
            for (int z = ccz - rd - 1; z <= ccz + rd + 1; z++) {
                //nearest point of this column to the camera
                double nx = Math.max(x * 16.0, Math.min(cam.x, x * 16.0 + 16.0)) - cam.x;
                double nz = Math.max(z * 16.0, Math.min(cam.z, z * 16.0 + 16.0)) - cam.z;
                double d = Math.sqrt(nx * nx + nz * nz);
                if (d >= r) continue;
                if (!ClientHooks.columnReady(ChunkPos.asLong(x, z), nowTick)) {
                    r = d;//stop before the nearest column that is not ready
                }
            }
        }
        //keep a block of margin and never less than one LOD section
        r -= 1.0;
        if (SeamFade.active) r = Math.min(r, SeamFade.start - 16.0);//the seam fade band needs the LOD under the vanilla terrain
        return r >= 32.0 ? (float) r : 0f;
    }
}
