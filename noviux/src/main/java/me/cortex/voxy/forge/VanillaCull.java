package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;

/**
 * Local port: LOD sections that lie completely inside the area where vanilla terrain is drawn are skipped when the LOD draw commands are built
 * (cmdgen.comp, SceneUniform.vanillaCullRadius, written by MDICSectionRenderer). The test in cmdgen is 3D spherical: the farthest corner of the
 * section AABB must be inside the radius, so it never culls more than the old xz-only test. Upstream Voxy draws them and hides them pixel by pixel under the vanilla terrain, which still costs all of their
 * vertex work, and the sections closest to the camera are the most detailed ones. Nothing visible changes: those pixels are vanilla terrain.
 * <p>
 * The radius (blocks, around the camera, xz) only covers chunk columns that are loaded and old enough for Embeddium to have built them
 * (ClientHooks.MASK_AFTER_TICKS, the same rule as the section mask): it stops just before the nearest column that is not ready yet, so freshly
 * loaded or still building terrain keeps its LOD and no hole can open while flying.
 * <p>
 * Track B (B19): re-wired after the 0.2.6 rebase disconnected it. <b>Off by default</b> (-Dnoviux.vanillaCull=true switches it on) so the
 * default behaviour of the branch does not change until it is tested in game.
 */
public final class VanillaCull {
    private VanillaCull() {}

    private static final boolean ENABLED = "true".equalsIgnoreCase(System.getProperty("noviux.vanillaCull", "false"));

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
        double maxR = rd * 16.0;//only for the height check below
        //high above the ground Embeddium stops drawing the terrain far below (its distance culling counts the vertical distance too) while those columns are still loaded and
        // "ready": culling their LOD here left a hole with the sky showing through. Past this height the cull is off and the exact section mask (VisibleSections) decides alone.
        int surface = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, (int) Math.floor(cam.x), (int) Math.floor(cam.z));
        if (cam.y - surface > maxR - 48.0) return 0f;
        //squared integer distances (block grid): no sqrt per column, one at the end. Using the camera's block instead of its exact position
        // is off by less than sqrt(2) blocks, covered by the larger margin below.
        int bx = (int) Math.floor(cam.x), bz = (int) Math.floor(cam.z);
        int ccx = bx >> 4, ccz = bz >> 4;
        long nowTick = mc.level.getGameTime();
        long rSq = (long) rd * 16L * rd * 16L;
        for (int x = ccx - rd - 1; x <= ccx + rd + 1; x++) {
            for (int z = ccz - rd - 1; z <= ccz + rd + 1; z++) {
                //nearest block of this column to the camera block
                long nx = Math.max(x * 16, Math.min(bx, x * 16 + 15)) - bx;
                long nz = Math.max(z * 16, Math.min(bz, z * 16 + 15)) - bz;
                long dSq = nx * nx + nz * nz;
                if (dSq >= rSq) continue;
                if (!ClientHooks.columnReady(ChunkPos.asLong(x, z), nowTick)) {
                    rSq = dSq;//stop before the nearest column that is not ready
                }
            }
        }
        double r = Math.sqrt((double) rSq);
        //keep two blocks of margin (block grid rounding) and never less than one LOD section
        r -= 2.0;
        if (SeamFade.active) r = Math.min(r, SeamFade.start - 16.0);//the seam fade band needs the LOD under the vanilla terrain
        return r >= 32.0 ? (float) r : 0f;
    }
}
