package me.cortex.voxy.seedgen.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.terrain.ClientWorldgen;
import me.cortex.voxy.seedgen.terrain.RealStructureWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import novigen.worldgen.NovigenBiomeSource;
import novigen.worldgen.NovigenChunkGenerator;

/**
 * Developer check, off unless the game is started with {@code -Dnoviux.seedgen.selfcheck=<chunkX>,<chunkZ>,<chunks>[;...]}: a dedicated server generates the named
 * squares the normal way, {@link SeedCore} builds the same squares from the seed, and the log says how many blocks and columns are the same and what the others are.
 * The server stops afterwards.
 */
public final class SeedSelfCheck {
    private static final String AREAS = System.getProperty("noviux.seedgen.selfcheck", "");
    private static final int THREADS = Integer.getInteger("noviux.seedgen.selfcheck.threads", Runtime.getRuntime().availableProcessors());
    private static final int LISTED = 25;

    private SeedSelfCheck() {}

    public static boolean wanted() {
        return !AREAS.isBlank();
    }

    /** the core for the overworld of a running server, made the way a client makes it: from the game's data files and the seed, not from the server's own objects */
    static SeedCore coreFor(ServerLevel level, long memory) {
        NovigenChunkGenerator real = (NovigenChunkGenerator) level.getChunkSource().getGenerator();
        RegistryAccess.Frozen access = ClientWorldgen.get();
        NovigenBiomeSource source = new NovigenBiomeSource(access.lookupOrThrow(Registries.BIOME), ((NovigenBiomeSource) real.getBiomeSource()).isContinental());
        source.initForSeed(level.getSeed());
        var noise = access.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        RealStructureWorld structures = RealStructureWorld.create(level.getSeed(), source, access, ClientWorldgen.resources(), noise, level.getMinBuildHeight() < -64, level.getMinBuildHeight(), level.getHeight());
        return SeedCore.create(structures, level.getSeed(), level.dimension(), ResourceKey.create(Registries.DIMENSION_TYPE, level.dimensionTypeId().location()), ClientWorldgen.resources(), true, memory);
    }

    public static void run(MinecraftServer server) {
        try {
            ServerLevel level = server.overworld();
            long started = System.nanoTime();
            SeedCore core = coreFor(level, 512L << 20);
            VoxySeedGen.LOGGER.info("[selfcheck] core ready in {} ms", (System.nanoTime() - started) / 1000000L);
            for (String area : AREAS.split(";")) {
                String[] parts = area.trim().split(",");
                check(level, core, Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()));
            }
            Map<String, String> failures = NovigenChunkGenerator.surfaceFailures();
            VoxySeedGen.LOGGER.info("[selfcheck] {} feature(s) failed in memory", failures.size());
            failures.forEach((name, reason) -> VoxySeedGen.LOGGER.info("[selfcheck]   {}: {}", name, reason));
            if (NovigenChunkGenerator.FEATURE_TIMES != null) {
                NovigenChunkGenerator.FEATURE_TIMES.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum())).limit(LISTED)
                        .forEach(e -> VoxySeedGen.LOGGER.info("[selfcheck]   {} ms {}", e.getValue().sum() / 1000000L, e.getKey()));
            }
        } catch (Throwable t) {
            VoxySeedGen.LOGGER.error("[selfcheck] failed", t);
        }
        VoxySeedGen.LOGGER.info("[selfcheck] done");
        server.halt(false);
    }

    private static void check(ServerLevel level, SeedCore core, int chunkX, int chunkZ, int size) throws InterruptedException {
        long started = System.nanoTime();
        List<Thread> workers = new ArrayList<>();
        AtomicInteger next = new AtomicInteger();
        SeedChunk[] built = new SeedChunk[size * size];
        for (int t = 0; t < THREADS; t++) {
            Thread worker = new Thread(() -> {
                for (int i; (i = next.getAndIncrement()) < built.length; ) {
                    try {
                        built[i] = core.chunk(chunkX + i % size, chunkZ + i / size);
                    } catch (Throwable e) {
                        VoxySeedGen.LOGGER.error("[selfcheck] chunk {} failed", i, e);
                    }
                }
            }, "SeedGen selfcheck " + t);
            worker.start();
            workers.add(worker);
        }
        for (Thread worker : workers) worker.join();
        long seedMillis = (System.nanoTime() - started) / 1000000L;

        started = System.nanoTime();
        LevelChunk[] real = new LevelChunk[built.length];
        // one more chunk all around, so every neighbour that reaches the square is decorated
        for (int z = -1; z <= size; z++) {
            for (int x = -1; x <= size; x++) {
                ChunkAccess chunk = level.getChunk(chunkX + x, chunkZ + z, ChunkStatus.FULL, true);
                if (x >= 0 && z >= 0 && x < size && z < size) real[z * size + x] = (LevelChunk) chunk;
            }
        }
        long realMillis = (System.nanoTime() - started) / 1000000L;
        for (LevelChunk chunk : real) chunk.postProcessGeneration();

        long columns = 0, sameHeight = 0, sameTop = 0, sameColumn = 0, blocks = 0, sameBlocks = 0, realPlants = 0, seedPlants = 0, groundSame = 0;
        Map<String, Integer> differences = new HashMap<>();
        Map<String, int[]> examples = new HashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < built.length; i++) {
            LevelChunk there = real[i];
            SeedChunk here = built[i];
            if (here == null) continue;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int realTop = there.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    int seedTop = here.getHighestBlock(x, z);
                    int floor = here.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                    columns++;
                    if (realTop == seedTop) sameHeight++;
                    pos.set(x, realTop, z);
                    BlockState a = there.getBlockState(pos);
                    if (a == here.getBlockState(pos) && realTop == seedTop) sameTop++;
                    pos.setY(floor);
                    if (there.getBlockState(pos) == here.getBlockState(pos)) groundSame++;
                    boolean whole = true;
                    for (int y = floor - 1; y <= Math.max(realTop, seedTop); y++) {
                        pos.setY(y);
                        BlockState r = there.getBlockState(pos);
                        BlockState s = here.getBlockState(pos);
                        if (r.isAir() && s.isAir()) continue;
                        blocks++;
                        if (!r.isAir() && y > floor) realPlants++;
                        if (!s.isAir() && y > floor) seedPlants++;
                        if (r == s) {
                            sameBlocks++;
                        } else {
                            whole = false;
                            String key = name(r) + " -> " + name(s);
                            differences.merge(key, 1, Integer::sum);
                            examples.putIfAbsent(key, new int[] {there.getPos().getMinBlockX() + x, y, there.getPos().getMinBlockZ() + z});
                        }
                    }
                    if (whole) sameColumn++;
                }
            }
        }
        VoxySeedGen.LOGGER.info(String.format(Locale.ROOT, "[selfcheck] AREA %d,%d (%d x %d chunks, %s): seed %d ms on %d threads (%.1f chunks/s), real %d ms", chunkX, chunkZ, size, size,
                level.getBiome(new BlockPos((chunkX << 4) + size * 8, 100, (chunkZ << 4) + size * 8)).unwrapKey().map(k -> k.location().toString()).orElse("?"), seedMillis, THREADS,
                size * size * 1000.0 / Math.max(1, seedMillis), realMillis));
        VoxySeedGen.LOGGER.info(String.format(Locale.ROOT, "[selfcheck]   same height %.2f%%, same top block %.2f%%, same ground block %.2f%%, whole column the same %.2f%%, blocks the same %.2f%%; blocks above ground real %d, seed %d",
                100.0 * sameHeight / columns, 100.0 * sameTop / columns, 100.0 * groundSame / columns, 100.0 * sameColumn / columns, 100.0 * sameBlocks / Math.max(1, blocks), realPlants, seedPlants));
        VoxySeedGen.LOGGER.info("[selfcheck]   {}", core.report());
        differences.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(LISTED).forEach(e -> {
            int[] at = examples.get(e.getKey());
            VoxySeedGen.LOGGER.info("[selfcheck]   {} x {} e.g. {} {} {}", e.getValue(), e.getKey(), at[0], at[1], at[2]);
        });
    }

    private static String name(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        String properties = state.toString();
        int bracket = properties.indexOf('[');
        return bracket < 0 ? id : id + properties.substring(bracket);
    }
}
