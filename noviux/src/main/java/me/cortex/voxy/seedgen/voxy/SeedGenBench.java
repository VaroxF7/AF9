package me.cortex.voxy.seedgen.voxy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import me.cortex.voxy.common.util.HardwareProfile;
import me.cortex.voxy.seedgen.SeedSource;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain;
import net.minecraft.client.Minecraft;

/**
 * {@code /voxy seedgen bench}: builds the LODs of the tiles around the player as a fill does, but into a store in memory that is thrown away, with the GPU working out
 * the terrain and without it, and says how fast each was and whether both made the same blocks. A fill that is at work waits as long.
 */
public final class SeedGenBench {
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    private SeedGenBench() {}

    public static void start(int tilesPerSide, Consumer<String> say) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) {
            say.accept("Join a world first.");
            return;
        }
        if (SeedFill.pregenerating()) {
            say.accept("Chunks are being pregenerated, which would be measured too. Try again when that is done, or end it with /voxy seedgen stop");
            return;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            say.accept("The benchmark is still running.");
            return;
        }
        SeedFill.Paused fill = SeedFill.pause(); // its work would be measured too
        var dimension = client.level.dimension();
        var type = client.level.dimensionTypeId();
        int tileX = Math.floorDiv(client.player.getBlockX(), 128) - tilesPerSide / 2;
        int tileZ = Math.floorDiv(client.player.getBlockZ(), 128) - tilesPerSide / 2;
        int threads = VoxySeedGenConfig.get().pregenWorkers();
        say.accept("Building " + tilesPerSide * tilesPerSide * 64 + " chunks with " + threads + " threads several times, the result follows here in a moment." + (fill == null ? "" : " The fill waits until then."));
        Thread runner = new Thread(() -> {
            List<String> lines = new ArrayList<>();
            try {
                if (fill != null) fill.awaitEnd();
                if (!(SeedSource.terrainFor(dimension) instanceof NovigenSeedTerrain terrain)) {
                    lines.add("There is nothing to measure: this dimension is not made by Novigen, or its seed is not known.");
                } else {
                    lines.add(HardwareProfile.get().describe());
                    CoreTileBench.compareGpu(terrain.core(dimension, type, SeedSource.generatesStructures(), VoxySeedGenConfig.get().memoryBytes()), tileX, tileZ, tilesPerSide, threads, lines);
                }
            } catch (Throwable e) {
                VoxySeedGen.LOGGER.error("Voxy SeedGen benchmark failed", e);
                lines.add("The benchmark failed: " + e + ". Details are in the log.");
            } finally {
                RUNNING.set(false);
                if (fill != null) client.execute(fill::resume);
            }
            lines.forEach(VoxySeedGen.LOGGER::info);
            client.execute(() -> lines.forEach(say));
        }, "VoxySeedGen bench");
        runner.setDaemon(true);
        runner.start();
    }
}
