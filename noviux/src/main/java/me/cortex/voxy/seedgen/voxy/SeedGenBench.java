package me.cortex.voxy.seedgen.voxy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import me.cortex.voxy.common.util.HardwareProfile;
import me.cortex.voxy.seedgen.SeedSource;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.core.SeedChunk;
import me.cortex.voxy.seedgen.core.SeedCore;
import me.cortex.voxy.seedgen.gpu.GroundAhead;
import me.cortex.voxy.seedgen.gpu.SeedGpu;
import me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

/**
 * {@code /voxy seedgen bench}: builds the LODs of the tiles around the player as a fill does, but into a store in memory that is thrown away, once with the GPU working out
 * the terrain and once without it, and says how fast each was and whether both made the same blocks.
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
        if (SeedFill.stillWorking()) {
            say.accept("A fill is running, its work would be measured too. End it first: /voxy seedgen stop");
            return;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            say.accept("The benchmark is still running.");
            return;
        }
        var dimension = client.level.dimension();
        var type = client.level.dimensionTypeId();
        int tileX = Math.floorDiv(client.player.getBlockX(), 128) - tilesPerSide / 2;
        int tileZ = Math.floorDiv(client.player.getBlockZ(), 128) - tilesPerSide / 2;
        int threads = VoxySeedGenConfig.get().pregenWorkers();
        say.accept("Building " + tilesPerSide * tilesPerSide * 64 + " chunks with " + threads + " threads, the result follows here.");
        Thread runner = new Thread(() -> {
            List<String> lines = new ArrayList<>();
            try {
                if (!(SeedSource.terrainFor(dimension) instanceof NovigenSeedTerrain terrain)) {
                    lines.add("There is nothing to measure: this dimension is not made by Novigen, or its seed is not known.");
                } else {
                    run(terrain.core(dimension, type, SeedSource.generatesStructures(), VoxySeedGenConfig.get().memoryBytes()), tileX, tileZ, tilesPerSide, threads, lines);
                }
            } catch (Throwable e) {
                VoxySeedGen.LOGGER.error("Voxy SeedGen benchmark failed", e);
                lines.add("The benchmark failed: " + e + ". Details are in the log.");
            } finally {
                GroundAhead.force(null);
                RUNNING.set(false);
            }
            lines.forEach(VoxySeedGen.LOGGER::info);
            client.execute(() -> lines.forEach(say));
        }, "VoxySeedGen bench");
        runner.setDaemon(true);
        runner.start();
    }

    private static void run(SeedCore core, int tileX, int tileZ, int size, int threads, List<String> lines) throws InterruptedException {
        lines.add(HardwareProfile.get().describe());
        // the first tiles pay for compiling (Java's, and the kernels of the GPU): they are built somewhere else and not counted
        CoreTileBench.run(core, tileX + 200, tileZ + 200, 2, 0, threads);
        long[] sums = new long[2];
        double[] speeds = new double[2];
        boolean gpu = SeedGpu.ready();
        for (int pass = gpu ? 1 : 0; pass >= 0; pass--) {
            GroundAhead.force(pass == 1);
            core.clear();
            speeds[pass] = CoreTileBench.run(core, tileX, tileZ, size, 0, threads);
            sums[pass] = checksum(core, tileX * 8, tileZ * 8, size * 8);
            lines.add(String.format(Locale.ROOT, "%s: %,.0f chunks per second.", pass == 1 ? "With the GPU" : "Without the GPU", speeds[pass]));
        }
        if (gpu) lines.add(sums[0] == sums[1] ? "Both made the same blocks." : "THE BLOCKS DIFFER between the two. Please turn the GPU off in the SeedGen settings.");
        else lines.add(SeedGpu.status().describe());
    }

    private static long checksum(SeedCore core, int chunkX, int chunkZ, int size) {
        long sum = 0L;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < size * size; i++) {
            SeedChunk chunk = core.chunk(chunkX + i % size, chunkZ + i / size);
            for (int column = 0; column < 256; column++) {
                int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, column & 15, column >> 4);
                long hash = i * 256L + column;
                for (int y = top; y > top - 24 && y >= chunk.getMinBuildHeight(); y--) {
                    hash = hash * 1_000_003L + y * 31L + Block.BLOCK_STATE_REGISTRY.getId(chunk.getBlockState(pos.set(column & 15, y, column >> 4)));
                }
                sum += hash * 0x9E3779B97F4A7C15L;
            }
        }
        return sum;
    }
}
