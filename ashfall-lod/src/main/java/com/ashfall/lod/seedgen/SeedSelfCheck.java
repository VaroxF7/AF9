package com.ashfall.lod.seedgen;

import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Developer check that runs without a window: builds tiles with SeedGen, lets the server generate the same chunks and
 * counts what differs, then stops the server.
 *
 * <p>Started by {@code -Dashfall.seedgen.selfcheck=minecraft:overworld,0,0;minecraft:the_nether,1,-2} (dimension, tile x,
 * tile z). Several tiles are built at once, which also tests that the generator can be used from many threads.
 */
public final class SeedSelfCheck {

    public static final String PROPERTY = "ashfall.seedgen.selfcheck";
    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/seedgen-check");
    private static final int SIZE = SeedTile.SIZE;

    private SeedSelfCheck() {
    }

    public static void runIfAsked(MinecraftServer server) {
        String areas = System.getProperty(PROPERTY);
        if (areas == null || areas.isBlank()) {
            return;
        }
        try {
            run(server, areas.split(";"));
        } catch (Throwable t) {
            LOGGER.error("SeedGen check failed", t);
        }
        server.halt(false);
    }

    private static void run(MinecraftServer server, String[] areas) {
        ServerLevel[] levels = new ServerLevel[areas.length];
        ProtoChunk[][] seed = new ProtoChunk[areas.length][SIZE * SIZE];
        SeedLight[] lights = new SeedLight[areas.length];
        int[][] tiles = new int[areas.length][];
        ExecutorService workers = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors()),
                work -> new SeedThread(work, "ashfall-seedgen-check"));
        SeedWorld remote = null;
        if (Boolean.getBoolean("ashfall.seedgen.asOnServer")) {
            long opened = System.nanoTime();
            CompletableFuture<SeedWorld> opening = SeedWorld.open(server.getWorldGenSettings().options().seed(), server);
            server.managedBlock(opening::isDone);
            remote = opening.join();
            LOGGER.info("The world for somebody else's server took {} ms", (System.nanoTime() - opened) / 1_000_000);
            LOGGER.info("Versions: {} and {}", SeedVersion.of(server.overworld()), SeedVersion.of(remote.level(Level.OVERWORLD)));
        }
        long start = System.nanoTime();
        CompletableFuture<?>[] builds = new CompletableFuture<?>[areas.length];
        for (int a = 0; a < areas.length; a++) {
            String[] part = areas[a].trim().split(",");
            ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(part[0]));
            levels[a] = server.getLevel(dimension);
            ServerLevel generatorLevel = remote == null ? levels[a] : remote.level(dimension);
            tiles[a] = new int[] {Integer.parseInt(part[1]), Integer.parseInt(part[2])};
            int area = a;
            builds[a] = CompletableFuture.runAsync(() -> SeedTile.build(generatorLevel, null, tiles[area][0], tiles[area][1], () -> false,
                    (chunk, light) -> {
                        seed[area][(chunk.getPos().z() & 15) * SIZE + (chunk.getPos().x() & 15)] = chunk;
                        lights[area] = light;
                    }), workers);
        }
        CompletableFuture<Void> all = CompletableFuture.allOf(builds);
        server.managedBlock(all::isDone);
        all.join();
        workers.shutdown();
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        int chunks = areas.length * SIZE * SIZE;
        LOGGER.info("SeedGen built {} chunks in {} ms, {} chunks/s", chunks, millis, chunks * 1000L / Math.max(1, millis));
        for (int a = 0; a < areas.length; a++) {
            compare(levels[a], areas[a], tiles[a], seed[a], lights[a]);
        }
        checkFill(server, levels[0]);
        if (remote != null) {
            remote.dispose();
        }
    }

    /** Runs the scheduler over a small circle: every chunk must arrive exactly once, and stored chunks must be skipped. */
    private static void checkFill(MinecraftServer server, ServerLevel level) {
        Set<Long> stored = ConcurrentHashMap.newKeySet();
        AtomicInteger twice = new AtomicInteger();
        SeedTarget target = new SeedTarget() {
            @Override
            public boolean hasChunk(int x, int z) {
                return x < 0 || stored.contains(ChunkPos.pack(x, z));
            }

            @Override
            public boolean hasRealChunk(int x, int z) {
                return x < 0;
            }

            @Override
            public void accept(ChunkAccess chunk, Light light) {
                if (!stored.add(chunk.getPos().pack())) twice.incrementAndGet();
            }
        };
        SeedTile.TIMES.clear();
        SeedGenerator generator = new SeedGenerator(level, target, false, null);
        long[] machine = new long[3];
        machineNanos();
        long start = System.nanoTime();
        CompletableFuture<Void> finished = CompletableFuture.runAsync(() -> {
            while (!generator.isFinished() && System.nanoTime() - start < Long.getLong("ashfall.seedgen.checkSeconds", 60) * 1_000_000_000L) {
                machine[0] += machineNanos();
                if ((System.nanoTime() - start) / 10_000_000_000L > machine[2]) {
                    machine[2]++;
                    LOGGER.info("    after {} s: {} chunks", machine[2] * 10, stored.size());
                }
                machine[1]++;
                generator.update(200, 200, Integer.getInteger("ashfall.seedgen.checkRadius", 30), 2, Runtime.getRuntime().availableProcessors());
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        server.managedBlock(finished::isDone);
        String status = generator.status() + " in " + (System.nanoTime() - start) / 1_000_000 + " ms";
        generator.stopAndWait();
        SeedTile.TIMES.forEach((step, time) -> LOGGER.info("    {} ms of thread time in {}", time.sum() / 1_000_000, step));
        LOGGER.info("scheduler: {} chunks, {} twice; {}", stored.size(), twice, status);
        LOGGER.info("a fixed piece of work took {} us meanwhile; compare speeds only between runs where this is alike", machine[0] / machine[1] / 1000);
    }

    /** Changes when any block does. */
    private static int everything(ProtoChunk[] seed) {
        int hash = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Map<BlockState, Integer> hashes = new HashMap<>();
        for (ProtoChunk chunk : seed) {
            for (int y = chunk.getMinY(); y <= chunk.getMaxY(); y++) {
                for (int i = 0; i < 256; i++) {
                    hash = hash * 31 + hashes.computeIfAbsent(chunk.getBlockState(pos.set(i & 15, y, i >> 4)), state -> state.toString().hashCode());
                }
            }
        }
        return hash;
    }

    /** Processor time of a fixed piece of work, since a shared test machine is not equally fast at all times. */
    private static long machineNanos() {
        long start = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
        int[] memory = new int[1 << 16];
        int x = 1;
        for (int i = 0; i < 400_000; i++) {
            x = x * 0x9E3779B1 + 7;
            memory[x >>> 16] += memory[x & 0xFFFF] + i;
        }
        return ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() - start + (memory[5] == 42 ? 1 : 0);
    }

    /** Changes when any visible top block does, to notice speed work that changes a result. */
    private static int surface(ProtoChunk[] seed) {
        int hash = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (ProtoChunk chunk : seed) {
            for (int i = 0; i < 256; i++) {
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4);
                hash = hash * 31 + y;
                hash = hash * 31 + chunk.getBlockState(pos.set(i & 15, y, i >> 4)).toString().hashCode();
            }
        }
        return hash;
    }

    private static void compare(ServerLevel level, String name, int[] tile, ProtoChunk[] seed, SeedLight light) {
        LOGGER.info("{}: surface {}, all blocks {}", name, Integer.toHexString(surface(seed)), Integer.toHexString(everything(seed)));
        long start = System.nanoTime();
        LevelChunk[] real = new LevelChunk[SIZE * SIZE];
        for (int i = 0; i < real.length; i++) {
            real[i] = level.getChunk(tile[0] * SIZE + i % SIZE, tile[1] * SIZE + i / SIZE);
        }
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        long blocks = 0;
        long sameBlocks = 0;
        int columns = 0;
        int sameHeight = 0;
        int sameTop = 0;
        int sameBiome = 0;
        int sameLight = 0;
        Map<String, Integer> differences = new TreeMap<>();
        Map<String, Integer> blockDifferences = new TreeMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < real.length; i++) {
            for (int c = 0; c < 256; c++) {
                int x = real[i].getPos().getMinBlockX() + (c & 15);
                int z = real[i].getPos().getMinBlockZ() + (c >> 4);
                int realTop = real[i].getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                int seedTop = seed[i].getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                columns++;
                if (realTop == seedTop) sameHeight++;
                BlockState realBlock = real[i].getBlockState(pos.set(x, realTop, z));
                BlockState seedBlock = seed[i].getBlockState(pos.set(x, seedTop, z));
                if (realBlock == seedBlock || realBlock.isAir() && seedBlock.isAir()) {
                    sameTop++;
                } else {
                    differences.merge(name(realBlock) + " -> " + name(seedBlock), 1, Integer::sum);
                }
                if (real[i].getBiome(x, realTop, z).equals(seed[i].getBiome(x, realTop, z))) sameBiome++;
                pos.set(x, realTop + 1, z);
                int realLight = level.getBrightness(LightLayer.BLOCK, pos) | level.getBrightness(LightLayer.SKY, pos) << 4;
                if (realLight == light.light(x, realTop + 1, z)) sameLight++;
                for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
                    BlockState a = real[i].getBlockState(pos.set(x, y, z));
                    BlockState b = seed[i].getBlockState(pos);
                    if (a.isAir() && b.isAir()) continue;
                    blocks++;
                    if (a == b) {
                        sameBlocks++;
                    } else {
                        blockDifferences.merge(name(a) + " -> " + name(b), 1, Integer::sum);
                    }
                }
            }
        }
        LOGGER.info("{}: height {}%, top block {}%, biome {}%, light above ground {}%, all blocks {}% (real chunks took {} ms)", name,
                percent(sameHeight, columns), percent(sameTop, columns), percent(sameBiome, columns), percent(sameLight, columns),
                percent(sameBlocks, blocks), millis);
        print("top", differences);
        print("any", blockDifferences);
    }

    private static void print(String what, Map<String, Integer> differences) {
        differences.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8)
                .forEach(e -> LOGGER.info("    {}: {} x real {}", what, e.getValue(), e.getKey()));
    }

    private static String name(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static String percent(long part, long whole) {
        return String.format(java.util.Locale.ROOT, "%.2f", whole == 0 ? 100.0 : 100.0 * part / whole);
    }
}
