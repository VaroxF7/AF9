package me.cortex.voxy.seedgen.gpu;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import me.cortex.voxy.seedgen.SeedSource;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.terrain.ColumnSpans;
import me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain;
import me.cortex.voxy.seedgen.terrain.SeedTerrain;
import me.cortex.voxy.seedgen.terrain.TerrainSettings;
import me.cortex.voxy.seedgen.terrain.TileGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Block;

/**
 * {@code /voxy seedgen bench}: builds the same square of 128 block tiles around the player twice with the SeedGen worker threads, once with the terrain heights
 * from the GPU and once on the CPU, and compares a checksum of every column (every span's height range, block and biome). Same checksums mean the GPU changed
 * nothing; the times say what it buys. Nothing is written to the LOD storage. Runs on its own thread and reports in the chat and the log.
 */
public final class SeedGpuBench {
    private static final TerrainSettings SETTINGS = new TerrainSettings(false, false, false, false);
    private static volatile boolean running;

    private SeedGpuBench() {}

    /** Starts the benchmark over {@code tilesPerSide x tilesPerSide} tiles; returns a first line for the chat. */
    public static String start(int tilesPerSide) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return "Noviux SeedGen bench: not in a world.";
        if (running) return "Noviux SeedGen bench: already running.";
        SeedGpu.Status gpu = SeedGpu.status();
        if (gpu.state() != SeedGpu.State.READY) return "Noviux SeedGen bench: " + gpu.describe();
        TileGenerator generator;
        try {
            generator = SeedSource.terrainFor(level.dimension());
        } catch (Throwable t) {
            return "Noviux SeedGen bench: could not build the SeedGen terrain: " + t;
        }
        if (!(generator instanceof NovigenSeedTerrain terrain)) return "Noviux SeedGen bench: SeedGen does not use the novigen terrain here.";
        final int originX = Math.floorDiv(mc.player.blockPosition().getX(), 128) * 128 - tilesPerSide * 64;
        final int originZ = Math.floorDiv(mc.player.blockPosition().getZ(), 128) * 128 - tilesPerSide * 64;
        final int threads = VoxySeedGenConfig.get().threads;
        running = true;
        Thread thread = new Thread(() -> run(mc, terrain, originX, originZ, tilesPerSide, threads), "Noviux SeedGen bench");
        thread.setDaemon(true);
        thread.start();
        return "Noviux SeedGen bench: " + tilesPerSide * tilesPerSide + " tiles of 128x128 on " + threads + " threads, GPU then CPU, result follows in the chat";
    }

    private static void run(Minecraft mc, NovigenSeedTerrain terrain, int originX, int originZ, int side, int threads) {
        List<String> lines = new ArrayList<>();
        try {
            // GPU first on cold tiles, then the CPU: the CPU pass finds the biome-grid caches the first pass filled, which only favours the CPU
            // warm-up on tiles far from the measured ones: the first GPU tile builds the OpenCL programs (seconds on a big GPU, once per session) and the first CPU
            // tiles are Java code that is not compiled yet; neither belongs in a comparison of a long fill
            long warmGpuMs = pass(terrain, originX + 8192, originZ + 8192, 2, threads, true, new long[4]);
            long warmCpuMs = pass(terrain, originX - 8192, originZ - 8192, 2, threads, false, new long[4]);
            lines.add(String.format("Noviux SeedGen bench warm-up: GPU start-up %,d ms for 4 tiles (kernel builds, once per session), CPU %,d ms for 4 tiles.", warmGpuMs, warmCpuMs));
            novigen.worldgen.NovigenBiomeSource.forgetGpuHeights();
            long[] gpuSums = new long[side * side];
            long gpuMs = pass(terrain, originX, originZ, side, threads, true, gpuSums);
            long[] cpuSums = new long[side * side];
            long cpuMs = pass(terrain, originX, originZ, side, threads, false, cpuSums);
            int different = 0;
            for (int i = 0; i < gpuSums.length; i++) if (gpuSums[i] != cpuSums[i]) different++;
            long columns = (long) side * side * 128 * 128;
            lines.add(String.format("Noviux SeedGen bench: %,d columns. GPU heights and biomes %,d ms (%,d columns/s), CPU %,d ms (%,d columns/s), x%.2f.", columns, gpuMs,
                    columns * 1000L / Math.max(1, gpuMs), cpuMs, columns * 1000L / Math.max(1, cpuMs), (double) cpuMs / Math.max(1, gpuMs)));
            lines.add(different == 0 ? "Every column is identical (" + gpuSums.length + " tile checksums equal)." : "DIFFERENT: " + different + " of " + gpuSums.length + " tile checksums differ between GPU and CPU!");
        } catch (Throwable t) {
            lines.add("Noviux SeedGen bench failed: " + t);
            VoxySeedGen.LOGGER.error("Noviux SeedGen bench failed", t);
        } finally {
            NovigenSeedTerrain.overrideGpuHeights(null);
            running = false;
        }
        for (String line : lines) VoxySeedGen.LOGGER.info(line);
        mc.execute(() -> {
            if (mc.player != null) for (String line : lines) mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(line));
        });
    }

    private static long pass(NovigenSeedTerrain terrain, int originX, int originZ, int side, int threads, boolean gpu, long[] sums) throws Exception {
        NovigenSeedTerrain.overrideGpuHeights(gpu);
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "Noviux SeedGen bench worker");
            t.setDaemon(true);
            return t;
        });
        long t0 = System.nanoTime();
        try {
            List<Future<?>> jobs = new ArrayList<>();
            for (int i = 0; i < side * side; i++) {
                final int index = i;
                final int ox = originX + (i % side) * 128, oz = originZ + (i / side) * 128;
                jobs.add(pool.submit(() -> {
                    long[] sum = new long[1];
                    terrain.buildTile(ox, oz, 128, 1, SETTINGS, new SeedTerrain.ColumnSink() {
                        @Override public boolean wantsChunk(int chunkX, int chunkZ) { return true; }
                        @Override public void column(int x, int z, int stride, ColumnSpans spans) {
                            long h = x * 31L + z;
                            for (int s = 0; s < spans.count(); s++) {
                                h = h * 1_000_003L + spans.bottom(s);
                                h = h * 1_000_003L + spans.top(s);
                                h = h * 1_000_003L + Block.BLOCK_STATE_REGISTRY.getId(spans.state(s));
                                h = h * 1_000_003L + spans.biome(s).unwrapKey().map(k -> k.location().hashCode()).orElse(0);
                            }
                            sum[0] += h * 0x9E3779B97F4A7C15L; // order independent: tiles are built column by column in a fixed order, the sum does not care
                        }
                        @Override public void chunkFinished(int chunkX, int chunkZ) {}
                    });
                    sums[index] = sum[0];
                    return null;
                }));
            }
            for (Future<?> f : jobs) f.get();
        } finally {
            pool.shutdownNow();
        }
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
