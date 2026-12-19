package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.seedgen.SeedSource;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import net.minecraft.client.Minecraft;

/**
 * Starts SeedGen's fill by itself, in the mode that keeps up around the player, once a world with a known seed is open and its LOD store is up.
 * Only that fill answers Voxy's requests for finer detail and fills ground the player moves to, so without it LODs stayed coarse and left holes.
 * Entirely client side; worlds that build LODs from the integrated server's real chunks are left alone (that path is started by hand).
 * Stopping the fill by hand keeps it off for the rest of that world session.
 */
public final class AutoFill {
    private static final int CHECK_EVERY_TICKS = 40;
    private static final int GIVE_UP_AFTER_TICKS = 20 * 60 * 10;

    private static Object levelKey;
    private static int ticks;
    private static boolean done;
    /** test switch (-Dnoviux.autofill.singleplayer=true): start the fill by itself in singleplayer too, so unattended runs need no typed command */
    private static final boolean SINGLEPLAYER_TEST = Boolean.getBoolean("noviux.autofill.singleplayer");

    private AutoFill() {}

    /** the LOD instance was shut down and made again (a reload): the fill is started again */
    public static void restart() {
        done = false;
        ticks = 0;
    }

    /** called by the user stopping the fill: not started again until the next world or dimension */
    public static void userStopped() {
        done = true;
    }

    /** client thread, every tick */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null) {
            levelKey = null;
            return;
        }
        if (level != levelKey) {
            levelKey = level;
            ticks = 0;
            done = false;
        }
        if (done || ++ticks % CHECK_EVERY_TICKS != 0) return;
        if (ticks > GIVE_UP_AFTER_TICKS) {
            done = true;
            return;
        }
        try {
            VoxySeedGenConfig config = VoxySeedGenConfig.get();
            if (!config.autoFill) {
                done = true;
                return;
            }
            if (SeedFill.stillWorking() || (!SINGLEPLAYER_TEST && SeedSource.canRunRealChunks(level.dimension()))) {
                done = true;
                return;
            }
            // the seed arrives a moment after joining, and the chunks around the player come first
            if (!SeedSource.canBuild(level.dimension())) return;
            VoxyInstance voxy = VoxyCommon.getInstance();
            if (voxy == null || !voxy.isRunning()) return;
            if (!level.getChunkSource().hasChunk(mc.player.getBlockX() >> 4, mc.player.getBlockZ() >> 4)) return;
            if (!config.continuous) {
                config.continuous = true;
                config.save();
            }
            var result = SeedFill.start(config.fillRadius, config.threads, false);
            VoxySeedGen.LOGGER.info("Voxy SeedGen auto start: {}", result.getString());
            done = true;
        } catch (Throwable t) {
            done = true;
            VoxySeedGen.LOGGER.warn("Voxy SeedGen auto start failed", t);
        }
    }
}
