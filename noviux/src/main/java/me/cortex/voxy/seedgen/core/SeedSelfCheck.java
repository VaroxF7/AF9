package me.cortex.voxy.seedgen.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.terrain.ClientWorldgen;
import me.cortex.voxy.seedgen.terrain.RealStructureWorld;
import me.cortex.voxy.seedgen.voxy.CoreTileBench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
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
    private static final int LISTED = Integer.getInteger("noviux.seedgen.selfcheck.listed", 25);

    private SeedSelfCheck() {}

    public static boolean wanted() {
        return !AREAS.isBlank();
    }

    /** the core for the overworld of a running server, made the way a client makes it: from the game's data files and the seed, not from the server's own objects */
    static SeedCore coreFor(ServerLevel level, long memory) {
        NovigenChunkGenerator real = (NovigenChunkGenerator) level.getChunkSource().getGenerator();
        RegistryAccess.Frozen access = ClientWorldgen.get();
        NovigenBiomeSource source = new NovigenBiomeSource(access.lookupOrThrow(Registries.BIOME), real.getNovigenBiomeSource().isContinental());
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
                if (parts[0].equals("tiles")) {
                    CoreTileBench.run(core, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]), THREADS);
                    continue;
                }
                if (parts[0].equals("gpu")) {
                    List<String> lines = new ArrayList<>();
                    CoreTileBench.compareGpu(core, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), THREADS, lines);
                    lines.forEach(line -> VoxySeedGen.LOGGER.info("[selfcheck] {}", line));
                    continue;
                }
                if (parts[0].equals("light")) {
                    light(level, core, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
                    continue;
                }
                if (parts[0].equals("again")) {
                    again(level, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]));
                    continue;
                }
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

    /** One number for everything that can be seen from above or from the side in the chunks SeedGen built, to tell whether a change in the code changed the picture. */
    private static String seen(SeedChunk[] built) {
        long hash = 0L;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (SeedChunk chunk : built) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int open = chunk.getHighestBlock(x, z); // what stands in the open, and the ground under it as deep as the ground around
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) open = Math.min(open, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, Math.floorMod(x + dx, 16), Math.floorMod(z + dz, 16)));
                    for (int y = chunk.getHighestBlock(x, z); y >= open - 2; y--) {
                        hash = hash * 6364136223846793005L + chunk.getBlockState(pos.set(x, y, z)).toString().hashCode() * 31L + y;
                    }
                }
            }
        }
        return Long.toHexString(hash);
    }

    private static SeedChunk[] build(SeedCore core, int chunkX, int chunkZ, int size, int threads) throws InterruptedException {
        List<Thread> workers = new ArrayList<>();
        AtomicInteger next = new AtomicInteger();
        SeedChunk[] built = new SeedChunk[size * size];
        for (int t = 0; t < threads; t++) {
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
        return built;
    }

    /** builds the same square again and again, first with all threads, then with one, then with all: nothing may depend on which thread was first or what was built before */
    private static void again(ServerLevel level, int chunkX, int chunkZ, int size, int times) throws InterruptedException {
        SeedChunk[] first = build(coreFor(level, 512L << 20), chunkX, chunkZ, size, THREADS);
        for (int i = 0; i < times; i++) {
            SeedChunk[] now = build(coreFor(level, 512L << 20), chunkX, chunkZ, size, i == 0 ? 1 : THREADS);
            compare("AGAIN " + chunkX + "," + chunkZ + " " + seen(first) + " " + seen(now) + " first -> time " + (i + 2), first, at -> now[at], now);
        }
    }

    private static void check(ServerLevel level, SeedCore core, int chunkX, int chunkZ, int size) throws InterruptedException, IOException {
        long started = System.nanoTime();
        SeedChunk[] built = build(core, chunkX, chunkZ, size, THREADS);
        long seedMillis = (System.nanoTime() - started) / 1000000L;

        started = System.nanoTime();
        LevelChunk[] real = new LevelChunk[built.length];
        // one more chunk all around, so every neighbour that reaches the square is decorated
        for (int z = -1; z <= size; z++) {
            for (int x = -1; x <= size; x++) {
                if (REVERSED) {
                    // the same chunks from the other end: a real world depends on the order its chunks are made in
                    level.getChunk(chunkX + size - 1 - x, chunkZ + size - 1 - z, ChunkStatus.FULL, true);
                    continue;
                }
                level.getChunk(chunkX + x, chunkZ + z, ChunkStatus.FULL, true);
            }
        }
        for (int i = 0; i < real.length; i++) real[i] = level.getChunk(chunkX + i % size, chunkZ + i / size);
        long realMillis = (System.nanoTime() - started) / 1000000L;
        for (LevelChunk chunk : real) chunk.postProcessGeneration();

        VoxySeedGen.LOGGER.info(String.format(Locale.ROOT, "[selfcheck] AREA %d,%d (%d x %d chunks, %s): seed %d ms on %d threads (%.1f chunks/s), real %d ms", chunkX, chunkZ, size, size,
                level.getBiome(new BlockPos((chunkX << 4) + size * 8, 100, (chunkZ << 4) + size * 8)).unwrapKey().map(k -> k.location().toString()).orElse("?"), seedMillis, THREADS,
                size * size * 1000.0 / Math.max(1, seedMillis), realMillis));
        VoxySeedGen.LOGGER.info("[selfcheck]   {}", core.report());
        VoxySeedGen.LOGGER.info("[selfcheck]   what can be seen has the number {}", seen(built));
        compare("real -> seed", real, i -> built[i], built);
        for (String place : SHOW.split(";")) {
            if (!place.isBlank()) show(core, place, chunkX, chunkZ, size, real, built);
        }
        if (!BEFORE.isBlank()) {
            Path before = Path.of(BEFORE + "." + chunkX + "." + chunkZ + "." + size);
            if (Files.exists(before)) {
                ChunkAccess[] then = read(before, built);
                compare("SeedGen of an earlier run -> SeedGen now", then, i -> built[i], built);
            } else {
                write(before, built);
            }
        }
        if (OTHER.isBlank()) return;
        Path file = Path.of(OTHER + "." + chunkX + "." + chunkZ + "." + size);
        if (Files.exists(file)) {
            ChunkAccess[] other = read(file, built);
            compare("real -> real generated in another order", real, i -> other[i], built);
            compare("other real -> seed", other, i -> built[i], built);
        } else {
            write(file, real);
        }
    }

    /** compares the voxels of a tile, light included, with what Voxy makes of the real chunks */
    private static void light(ServerLevel level, SeedCore core, int tileX, int tileZ) {
        var engine = CoreTileBench.engineInMemory();
        SeedTile tile = new SeedTile(core, engine.getMapper());
        LevelChunk[] real = new LevelChunk[64];
        for (int i = 0; i < 64; i++) real[i] = level.getChunk((tileX << 3) + (i & 7), (tileZ << 3) + (i >> 3));
        tile.make(tileX << 3, tileZ << 3, 0L);
        var sky = level.getLightEngine().getLayerListener(net.minecraft.world.level.LightLayer.SKY);
        var glow = level.getLightEngine().getLayerListener(net.minecraft.world.level.LightLayer.BLOCK);
        long[] counts = new long[4];
        Map<String, Integer> differences = new HashMap<>();
        Map<String, String> examples = new HashMap<>();
        var mapper = engine.getMapper();
        tile.sections(voxels -> {
            LevelChunk chunk = real[(voxels.z & 7) << 3 | voxels.x & 7];
            var section = chunk.getSection(chunk.getSectionIndexFromSectionY(voxels.y));
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int at = 0; at < 4096; at++) {
                BlockState state = section.getBlockState(at & 15, at >> 8, at >> 4 & 15);
                long voxel = voxels.section[at];
                counts[0]++;
                if (me.cortex.voxy.common.world.other.Mapper.getBlockId(voxel) != mapper.getIdForBlockState(state)) continue;
                counts[1]++;
                pos.set((voxels.x << 4) + (at & 15), (voxels.y << 4) + (at >> 8), (voxels.z << 4) + (at >> 4 & 15));
                int wanted = Math.min(15, glow.getLightValue(pos)) << 4 | Math.min(15, sky.getLightValue(pos));
                int got = me.cortex.voxy.common.world.other.Mapper.getLightId(voxel);
                if (wanted == got) {
                    counts[2]++;
                } else {
                    if (Math.abs((wanted & 15) - (got & 15)) <= 1 && wanted >> 4 == got >> 4) counts[3]++;
                    String key = String.format(Locale.ROOT, "%02x -> %02x in %s", wanted, got, name(state));
                    differences.merge(key, 1, Integer::sum);
                    examples.putIfAbsent(key, pos.toShortString());
                }
            }
        });
        VoxySeedGen.LOGGER.info(String.format(Locale.ROOT, "[selfcheck] LIGHT tile %d,%d: %,d voxels, %.2f%% the same block, of those %.3f%% the same light and %.3f%% one level off", tileX, tileZ, counts[0],
                100.0 * counts[1] / counts[0], 100.0 * counts[2] / counts[1], 100.0 * counts[3] / counts[1]));
        differences.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(LISTED).forEach(e ->
                VoxySeedGen.LOGGER.info("[selfcheck]   {} x {} e.g. {}", e.getValue(), e.getKey(), examples.get(e.getKey())));
    }

    private static final String OTHER = System.getProperty("noviux.seedgen.selfcheck.other", "");
    /** where SeedGen's own chunks are kept, for a later run to compare with */
    private static final String BEFORE = System.getProperty("noviux.seedgen.selfcheck.before", "");
    /** a part of a difference's name: how far from the chunk's edge it occurs is listed */
    private static final String EDGE = System.getProperty("noviux.seedgen.selfcheck.edge", "");
    private static final int SHOWN = Integer.getInteger("noviux.seedgen.selfcheck.shown", 30);
    private static final String SHOW = System.getProperty("noviux.seedgen.selfcheck.show", "");
    private static final boolean REVERSED = Boolean.getBoolean("noviux.seedgen.selfcheck.reversed");

    private static void show(SeedCore core, String place, int chunkX, int chunkZ, int size, ChunkAccess[] real, SeedChunk[] built) {
        int x = Integer.parseInt(place.split(",")[0].trim());
        int z = Integer.parseInt(place.split(",")[1].trim());
        int i = ((z >> 4) - chunkZ) * size + (x >> 4) - chunkX;
        if (x >> 4 < chunkX || x >> 4 >= chunkX + size || i < 0 || i >= built.length) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int top = Math.max(top(real[i], x & 15, z & 15), built[i].getHighestBlock(x & 15, z & 15));
        VoxySeedGen.LOGGER.info("[selfcheck] COLUMN {},{} ground {}", x, z, built[i].getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15));
        for (int y = top; y > top - SHOWN; y--) {
            pos.set(x & 15, y, z & 15);
            VoxySeedGen.LOGGER.info("[selfcheck]     {} {} | {}", y, name(real[i].getBlockState(pos)), name(built[i].getBlockState(pos)) + core.whoWrote(x, y, z).replaceAll("Block\\{[a-z_]*:|persistent=false,|waterlogged=false|[\\[\\]}]", ""));
        }
    }

    private static int top(ChunkAccess chunk, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, 0, z);
        for (int y = chunk.getMaxBuildHeight() - 1; y >= chunk.getMinBuildHeight(); y--) {
            if (!chunk.getBlockState(pos.setY(y)).isAir()) return y;
        }
        return chunk.getMinBuildHeight() - 1;
    }

    private static void write(Path file, ChunkAccess[] chunks) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file)), 1 << 16))) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (ChunkAccess chunk : chunks) {
                for (int y = chunk.getMinBuildHeight(); y < chunk.getMaxBuildHeight(); y++) {
                    for (int at = 0; at < 256; at++) out.writeInt(Block.getId(chunk.getBlockState(pos.set(at & 15, y, at >> 4))));
                }
            }
        }
    }

    private static ChunkAccess[] read(Path file, SeedChunk[] like) throws IOException {
        ChunkAccess[] chunks = new ChunkAccess[like.length];
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)), 1 << 16))) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int i = 0; i < like.length; i++) {
                SeedChunk chunk = like[i].bare();
                for (int y = chunk.getMinBuildHeight(); y < chunk.getMaxBuildHeight(); y++) {
                    for (int at = 0; at < 256; at++) {
                        BlockState state = Block.stateById(in.readInt());
                        pos.set(at & 15, y, at >> 4);
                        if (chunk.getBlockState(pos) != state) chunk.put(chunk.getSectionIndex(y), at & 15, y & 15, at >> 4, state);
                    }
                }
                chunks[i] = chunk;
            }
        }
        return chunks;
    }

    private static void compare(String what, ChunkAccess[] first, IntFunction<ChunkAccess> second, SeedChunk[] built) {
        long columns = 0, sameHeight = 0, sameTop = 0, sameColumn = 0, blocks = 0, sameBlocks = 0, realPlants = 0, seedPlants = 0, groundSame = 0;
        Map<String, Integer> differences = new HashMap<>();
        Map<String, Integer> edges = new java.util.TreeMap<>();
        Map<String, int[]> examples = new HashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < built.length; i++) {
            ChunkAccess there = first[i];
            ChunkAccess here = second.apply(i);
            if (here == null || there == null) continue;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int realTop = top(there, x, z);
                    int seedTop = top(here, x, z);
                    int floor = built[i].getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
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
                            if (!EDGE.isBlank() && key.contains(EDGE)) edges.merge("d" + Math.min(Math.min(x, 15 - x), Math.min(z, 15 - z)), 1, Integer::sum);
                            examples.putIfAbsent(key, new int[] {there.getPos().getMinBlockX() + x, y, there.getPos().getMinBlockZ() + z});
                        }
                    }
                    if (whole) sameColumn++;
                }
            }
        }
        VoxySeedGen.LOGGER.info(String.format(Locale.ROOT, "[selfcheck]  %s: same height %.2f%%, same top block %.2f%%, same ground block %.2f%%, whole column the same %.2f%%, blocks the same %.2f%%; blocks above ground %d, %d",
                what, 100.0 * sameHeight / columns, 100.0 * sameTop / columns, 100.0 * groundSame / columns, 100.0 * sameColumn / columns, 100.0 * sameBlocks / Math.max(1, blocks), realPlants, seedPlants));
        if (!EDGE.isBlank()) {
            VoxySeedGen.LOGGER.info("[selfcheck]   places in the chunk of {}: {}", EDGE, edges);
        }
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
