package me.cortex.voxy.forge;

import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.File;
import java.nio.file.Files;

/**
 * Debug self check (-Dnoviux.seedgenverify=<save folder name>): opens that world, waits for the real chunks around the player to load, then compares SeedGen's client side
 * generator with them (terrain height, fluid top, biome, surface block), writes the report to <debug dir>/seedgen-verify.txt and quits the game.
 */
public final class SeedGenSelfCheck {
    private SeedGenSelfCheck() {}

    public static final String WORLD = System.getProperty("noviux.seedgenverify");
    private static final int WAIT_TICKS = Integer.getInteger("noviux.seedgenverify.wait", 20 * 40);
    private static final int RADIUS = Integer.getInteger("noviux.seedgenverify.radius", 6);
    private static int state;//0 menu, 1 loading, 2 waiting, 3 done
    private static long ticks, joinedAt;

    public static void register() {
        if (WORLD == null || WORLD.isEmpty()) return;
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(SeedGenSelfCheck.class);
        Logger.info("noviux seedgen self check: enabled for world " + WORLD);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || state == 3) return;
        var mc = Minecraft.getInstance();
        ticks++;
        try {
            if (state == 0) {
                if (mc.level == null && mc.screen instanceof TitleScreen && ticks > 60) {
                    state = 1;
                    mc.createWorldOpenFlows().loadLevel(mc.screen, WORLD);
                }
            } else if (state == 1) {
                if (mc.level != null && mc.player != null) {
                    joinedAt = ticks;
                    state = 2;
                }
            } else if (state == 2 && ticks - joinedAt > WAIT_TICKS) {
                state = 3;
                run(mc);
            }
        } catch (Throwable t) {
            Logger.error("seedgen self check failed", t);
            write("FAILED " + t);
            state = 3;
            mc.stop();
        }
    }

    private static void run(Minecraft mc) {
        var terrain = me.cortex.voxy.seedgen.SeedSource.terrainFor(mc.level.dimension());
        final int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
        final var level = mc.level;
        Thread t = new Thread(() -> {
            String report;
            if (terrain instanceof me.cortex.voxy.seedgen.terrain.ClientChunkTerrain cct) {
                report = cct.verify(level, cx, cz, RADIUS);
            } else {
                report = "SeedGen terrain is " + (terrain == null ? "null" : terrain.getClass().getSimpleName()) + ", not the client chunk generator";
            }
            write(report);
            mc.execute(mc::stop);
        }, "SeedGen self check");
        t.setDaemon(true);
        t.start();
    }

    private static void write(String text) {
        try {
            VoxyDebug.DIR.mkdirs();
            Files.writeString(new File(VoxyDebug.DIR, "seedgen-verify.txt").toPath(), text + System.lineSeparator());
        } catch (Throwable ignored) {}
    }
}
