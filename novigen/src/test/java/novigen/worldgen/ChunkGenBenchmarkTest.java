package novigen.worldgen;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

import novigen.config.NovigenConfig;

/**
 * Offline chunk generation benchmark (no game, no server). Opt-in: set the environment variable NOVIGEN_BENCH=1.
 * Prints times per stage, per-column costs, multi-thread throughput, a CPU profile and hashes of everything generated
 * (equal hashes before and after a change mean identical output on this sample).
 */
class ChunkGenBenchmarkTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 416;
    private static final int SEA = 63;
    private static final long SEED = 42L;

    private static Registry<Biome> registry;

    @BeforeAll
    static void bootstrap() {
        assumeTrue("1".equals(System.getenv("NOVIGEN_BENCH")), "benchmark only with NOVIGEN_BENCH=1");
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        registry = ColumnParityTest.moddedBiomes();
    }

    private record World(NovigenBiomeSource source, NovigenChunkGenerator generator) {}

    /** a new biome source and generator: every cache is cold */
    private static World world() {
        NovigenBiomeSource source = new NovigenBiomeSource(registry.asLookup(), true);
        source.initForSeed(SEED);
        return new World(source, new NovigenChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true));
    }

    private static StructureManager noStructures() {
        return new StructureManager(null, null, null) {
            @Override
            public List<StructureStart> startsForStructure(ChunkPos pos, java.util.function.Predicate<Structure> filter) {
                return List.of();
            }

            @Override
            public List<StructureStart> startsForStructure(net.minecraft.core.SectionPos pos, Structure structure) {
                return List.of();
            }
        };
    }

    private static ProtoChunk empty(int cx, int cz) {
        return new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), registry, null);
    }

    private static final String[] STAGES = {"biomes", "noise(fill)", "surface", "caves(noise)", "post-carve"};

    private static ProtoChunk generate(World w, int cx, int cz, long[] ns) {
        ProtoChunk chunk = empty(cx, cz);
        long t0 = System.nanoTime();
        chunk.fillBiomesFromNoise(w.source, Climate.empty());
        long t1 = System.nanoTime();
        w.generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
        long t2 = System.nanoTime();
        w.generator.buildSurface(SEED, chunk);
        long t3 = System.nanoTime();
        if (NovigenConfig.generateCaves) w.generator.carveNoiseCaves(chunk, SEED, false);
        long t4 = System.nanoTime();
        // the rest of applyCarvers that needs no level (mountain rivers, floating layers); vanilla carvers need a WorldGenRegion and are not measured
        boolean caves = NovigenConfig.generateCaves;
        NovigenConfig.generateCaves = false;
        try {
            if (ns != null) w.generator.applyCarvers(null, SEED, null, null, null, chunk, GenerationStep.Carving.AIR);
        } finally {
            NovigenConfig.generateCaves = caves;
        }
        long t5 = System.nanoTime();
        if (ns != null) {
            ns[0] += t1 - t0;
            ns[1] += t2 - t1;
            ns[2] += t3 - t2;
            ns[3] += t4 - t3;
            ns[4] += t5 - t4;
        }
        return chunk;
    }

    /** chunk coordinates of an 8x8 area of each terrain kind */
    private static Map<String, int[]> areas() {
        World w = world();
        Map<String, int[]> found = new LinkedHashMap<>();
        Random r = new Random(7);
        for (int i = 0; i < 200_000 && found.size() < 3; i++) {
            int cx = r.nextInt(3000) - 1500, cz = r.nextInt(3000) - 1500;
            int mountain = 0, ocean = 0, low = 0;
            for (int dx = 0; dx <= 128; dx += 32) {
                for (int dz = 0; dz <= 128; dz += 32) {
                    int x = cx * 16 + dx, z = cz * 16 + dz;
                    int h = w.source.heightAt(x, z, SEA);
                    if (NovigenTerrain.mountainMask(w.source.getTerrainNoise(), x, z) > 0.5f && h > SEA + 40) mountain++;
                    if (h < SEA - 4) ocean++;
                    if (h > SEA + 2 && h < SEA + 25) low++;
                }
            }
            if (mountain >= 20) found.putIfAbsent("mountains", new int[] {cx, cz});
            if (ocean >= 25) found.putIfAbsent("ocean", new int[] {cx, cz});
            if (low >= 25) found.putIfAbsent("lowland", new int[] {cx, cz});
        }
        return found;
    }

    private static final Map<BlockState, Integer> IDS = new java.util.IdentityHashMap<>();

    /** a stable number per block state (the registry ids are not set up in a plain unit test) */
    private static int id(BlockState state) {
        return IDS.computeIfAbsent(state, s -> s.toString().hashCode());
    }

    private static long hashChunk(ProtoChunk chunk) {
        long h = 1125899906842597L;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = MIN_Y; y < MIN_Y + HEIGHT; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    h = h * 31 + id(chunk.getBlockState(p.set(x, y, z)));
                }
            }
        }
        for (var section : chunk.getSections()) {
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    for (int z = 0; z < 4; z++) {
                        h = h * 31 + section.getNoiseBiome(x, y, z).unwrapKey().map(k -> k.location().hashCode()).orElse(0);
                    }
                }
            }
        }
        return h;
    }

    @Test
    void benchmark() throws Exception {
        System.out.println("BENCH cpus " + Runtime.getRuntime().availableProcessors() + " java " + System.getProperty("java.version")
                + " caves " + NovigenConfig.generateCaves + " tectonic " + NovigenConfig.tectonicTerrain);
        Map<String, int[]> areas = areas();
        areas.forEach((k, v) -> System.out.println("BENCH area " + k + " chunk " + v[0] + "," + v[1]));

        // warm up the JIT on other chunks
        for (int round = 0; round < 2; round++) {
            for (int[] a : areas.values()) {
                World w = world();
                for (int i = 0; i < 24; i++) generate(w, a[0] + 20 + i % 6, a[1] + 20 + i / 6, new long[5]);
            }
        }

        stages(areas);
        columns(areas);
        lod(areas);
        features(areas);
        threads(areas);
        profile(areas);
        hashes(areas);
    }

    private void stages(Map<String, int[]> areas) {
        System.out.println("BENCH STAGES ms per chunk, one thread, 8x8 chunk areas, cold caches per area (best of 3)");
        System.out.printf("BENCH STAGES %-10s %12s %12s %12s %12s %12s %12s%n", "area", STAGES[0], STAGES[1], STAGES[2], STAGES[3], STAGES[4], "total");
        double[] all = new double[6];
        for (Map.Entry<String, int[]> a : areas.entrySet()) {
            long[] best = null;
            long bestTotal = Long.MAX_VALUE;
            for (int round = 0; round < 3; round++) {
                World w = world();
                long[] ns = new long[5];
                for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) generate(w, a.getValue()[0] + x, a.getValue()[1] + z, ns);
                long total = ns[0] + ns[1] + ns[2] + ns[3] + ns[4];
                if (total < bestTotal) {
                    bestTotal = total;
                    best = ns;
                }
            }
            double[] ms = new double[6];
            for (int i = 0; i < 5; i++) ms[i] = best[i] / 64e6;
            ms[5] = bestTotal / 64e6;
            for (int i = 0; i < 6; i++) all[i] += ms[i] / areas.size();
            System.out.printf("BENCH STAGES %-10s %12.2f %12.2f %12.2f %12.2f %12.2f %12.2f%n", a.getKey(), ms[0], ms[1], ms[2], ms[3], ms[4], ms[5]);
        }
        System.out.printf("BENCH STAGES %-10s %12.2f %12.2f %12.2f %12.2f %12.2f %12.2f%n", "mean", all[0], all[1], all[2], all[3], all[4], all[5]);
    }

    private interface ColumnJob {
        long run(World w, int x, int z);
    }

    private static double microsPerColumn(int[] area, int stride, ColumnJob job) {
        long best = Long.MAX_VALUE;
        long sink = 0;
        for (int round = 0; round < 3; round++) {
            World w = world();
            long t = System.nanoTime();
            for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) sink += job.run(w, area[0] * 16 + x * stride, area[1] * 16 + z * stride);
            best = Math.min(best, System.nanoTime() - t);
        }
        if (sink == 42) System.out.print("");
        return best / (128.0 * 128.0) / 1000.0;
    }

    private void columns(Map<String, int[]> areas) {
        System.out.println("BENCH COLUMN microseconds per call, 128x128 columns, cold caches");
        for (Map.Entry<String, int[]> a : areas.entrySet()) {
            int[] c = a.getValue();
            double climate = microsPerColumn(c, 1, (w, x, z) -> (long) w.source.climateAt(x, z)[0]);
            double biome = microsPerColumn(c, 1, (w, x, z) -> w.source.getBiomeAtBlock(x, z).hashCode());
            double height = microsPerColumn(c, 1, (w, x, z) -> w.source.heightAt(x, z, SEA));
            double river = microsPerColumn(c, 1, (w, x, z) -> (long) NovigenTerrain.riverBlockDistance(w.source.getTerrainNoise(), x, z));
            double mask = microsPerColumn(c, 1, (w, x, z) -> (long) NovigenTerrain.mountainMask(w.source.getTerrainNoise(), x, z));
            double cave = microsPerColumn(c, 1, (w, x, z) -> {
                int g = w.source.heightAt(x, z, SEA);
                NovigenCaveField f = new NovigenCaveField(w.source.getTerrainNoise());
                long n = 0;
                for (int y = MIN_Y + NovigenCaveField.FLOOR_MARGIN; y <= g; y++) if (f.isCave(x, y, z, g, MIN_Y)) n++;
                return n;
            });
            System.out.printf("BENCH COLUMN %-10s climate %.2f  getBiomeAtBlock %.2f  height %.2f  riverBlockDistance %.2f  mountainMask %.2f  height+full cave column %.2f%n",
                    a.getKey(), climate, biome, height, river, mask, cave);
        }
    }

    private void lod(Map<String, int[]> areas) {
        System.out.println("BENCH LOD SeedGen column (NovigenColumns.buildColumn, what NovigenSeedTerrain calls per column), 128x128 columns per cell, cold caches");
        for (Map.Entry<String, int[]> a : areas.entrySet()) {
            StringBuilder line = new StringBuilder(String.format("BENCH LOD %-10s us/column:", a.getKey()));
            for (int stride : new int[] {1, 2, 4, 8, 16}) {
                BlockState[] states = new BlockState[HEIGHT];
                double us = microsPerColumn(a.getValue(), stride, (w, x, z) -> NovigenColumns.buildColumn(w.source, null, x, z, MIN_Y, HEIGHT, SEA, states, null));
                int perSide = 128 / stride;
                line.append(String.format("  stride %d: %.1f (128x128 tile %.0f ms)", stride, us, us * perSide * perSide / 1000.0));
            }
            System.out.println(line);
        }
    }

    // ------------------------------------------------------------ Novigen's own decorators on a stand-in level

    private static WorldGenLevel level(Map<Long, ProtoChunk> chunks) {
        net.minecraft.core.RegistryAccess access = new net.minecraft.core.RegistryAccess.ImmutableRegistryAccess(List.of(registry));
        InvocationHandler h = (proxy, method, args) -> {
            Class<?>[] types = method.getParameterTypes();
            String name = method.getName();
            if (types.length > 0 && types[0] == BlockPos.class) {
                BlockPos p = (BlockPos) args[0];
                ProtoChunk c = chunks.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
                if (method.getReturnType() == BlockState.class) {
                    return c == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : c.getBlockState(p);
                }
                if (method.getReturnType() == net.minecraft.world.level.material.FluidState.class) {
                    return c == null ? net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState() : c.getFluidState(p);
                }
                if (name.equals("ensureCanWrite")) return c != null;
                if (args.length >= 3 && args[1] instanceof BlockState s) {
                    if (c == null) return false;
                    c.setBlockState(p.immutable(), s, false);
                    return true;
                }
            }
            if (method.getReturnType() == int.class && types.length == 3 && types[0] == Heightmap.Types.class) {
                int x = (Integer) args[1], z = (Integer) args[2];
                ProtoChunk c = chunks.get(ChunkPos.asLong(x >> 4, z >> 4));
                return c == null ? MIN_Y : c.getHeight((Heightmap.Types) args[0], x & 15, z & 15) + 1;
            }
            if (types.length == 0 && name.equals("getMinBuildHeight")) return MIN_Y;
            if (types.length == 0 && name.equals("getHeight")) return HEIGHT;
            if (types.length == 0 && name.equals("getMaxBuildHeight")) return MIN_Y + HEIGHT;
            if (types.length == 0 && name.equals("registryAccess")) return access;
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            if (method.getReturnType() == long.class) return SEED;
            if (method.getReturnType() == int.class && types.length == 0) {
                return name.startsWith("getMin") || name.equals("m_141937_") ? MIN_Y : HEIGHT;
            }
            if (method.getReturnType() == RandomSource.class) return RandomSource.create(SEED);
            throw new UnsupportedOperationException(name);
        };
        return (WorldGenLevel) Proxy.newProxyInstance(ChunkGenBenchmarkTest.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class}, h);
    }

    private interface Decorator {
        void run(WorldGenLevel level, ChunkPos pos, World w, RandomSource rand);
    }

    private void features(Map<String, int[]> areas) {
        Map<String, Decorator> list = new LinkedHashMap<>();
        list.put("trees", (l, p, w, r) -> NovigenTrees.populateChunk(l, p, w.source, SEA, r));
        list.put("riverLife", (l, p, w, r) -> NovigenRiverLife.populateChunk(l, p, w.source, SEA, r));
        list.put("waterLife", (l, p, w, r) -> NovigenWaterLife.populateChunk(l, p, w.source, SEA, r));
        list.put("seaLife", (l, p, w, r) -> NovigenSeaLife.populateChunk(l, p, w.source, SEA, r));
        list.put("fallenTrees", (l, p, w, r) -> NovigenFallenTrees.populateChunk(l, p, w.source, SEA, r));
        list.put("flowerFields", (l, p, w, r) -> NovigenFlowerFields.populateChunk(l, p, w.source, SEA, r));
        list.put("wildPlants", (l, p, w, r) -> {
            NovigenWildPlants.populateChunk(l, p, w.source, SEA, r);
            NovigenWildPlants.populateShallows(l, p, w.source, SEA, r);
        });
        list.put("islandLife", (l, p, w, r) -> NovigenIslandLife.populateChunk(l, p, w.source, SEA, r));
        list.put("forestFloor", (l, p, w, r) -> NovigenForestFloor.populateChunk(l, p, w.source, SEA, r));
        list.put("mountainLife", (l, p, w, r) -> NovigenMountainLife.populateChunk(l, p, w.source, SEA, r));
        list.put("caveDecor", (l, p, w, r) -> NovigenCaveDecor.populateChunk(l, w.generator, p, w.source, noStructures(), r));
        list.put("rockLayers", (l, p, w, r) -> NovigenRockLayers.populateChunk(l, p, w.source));
        list.put("caveSlabs", (l, p, w, r) -> NovigenCaveSlabsGen.populateChunk(l, p, r));
        list.put("geysers", (l, p, w, r) -> NovigenGeysers.populateChunk(l, p, w.source, SEA, r));
        list.put("treeGuard", (l, p, w, r) -> NovigenTreeGuard.sweep(l, p, SEA));
        list.put("leafSweep", (l, p, w, r) -> NovigenLeafSweep.sweep(l, p));
        list.put("snowCleanup", (l, p, w, r) -> NovigenSnowCleanup.dropUnsupported(l, p));
        System.out.println("BENCH FEATURES Novigen's own decorators, ms per chunk (stand-in level; vanilla/modded biome features, ores and structures are NOT in this)");
        for (Map.Entry<String, int[]> a : areas.entrySet()) {
            World w = world();
            Map<Long, ProtoChunk> chunks = new java.util.HashMap<>();
            int ax = a.getValue()[0], az = a.getValue()[1];
            for (int x = -1; x <= 6; x++) {
                for (int z = -1; z <= 6; z++) {
                    ProtoChunk c = generate(w, ax + x, az + z, null);
                    c.setStatus(ChunkStatus.CARVERS);
                    chunks.put(ChunkPos.asLong(ax + x, az + z), c);
                }
            }
            WorldGenLevel level = level(chunks);
            long[] ns = new long[list.size()];
            Map<String, String> failed = new LinkedHashMap<>();
            for (int x = 0; x < 6; x++) {
                for (int z = 0; z < 6; z++) {
                    ChunkPos pos = new ChunkPos(ax + x, az + z);
                    RandomSource rand = RandomSource.create(SEED ^ (pos.x * 341873128712L + pos.z * 132897987541L));
                    int i = 0;
                    for (Map.Entry<String, Decorator> d : list.entrySet()) {
                        long t = System.nanoTime();
                        try {
                            d.getValue().run(level, pos, w, rand);
                        } catch (Throwable e) {
                            failed.putIfAbsent(d.getKey(), String.valueOf(e));
                        }
                        ns[i++] += System.nanoTime() - t;
                    }
                }
            }
            StringBuilder line = new StringBuilder(String.format("BENCH FEATURES %-10s", a.getKey()));
            double sum = 0;
            int i = 0;
            for (String name : list.keySet()) {
                double ms = ns[i++] / 36e6;
                sum += ms;
                line.append(String.format(" %s%s %.2f", name, failed.containsKey(name) ? "(FAILED)" : "", ms));
            }
            System.out.println(line.append(String.format("  | sum %.2f", sum)));
            failed.forEach((k, v) -> System.out.println("BENCH FEATURES failed " + k + ": " + v));
        }
    }

    private void threads(Map<String, int[]> areas) throws Exception {
        System.out.println("BENCH THREADS chunks per second (biomes+noise+surface+caves), 192 chunks, one shared biome source like the server's");
        for (int threads : new int[] {1, 4, 8, 12, 16}) {
            double best = 0;
            for (int round = 0; round < 3; round++) {
                World w = world();
                var pool = Executors.newFixedThreadPool(threads);
                List<java.util.concurrent.Future<?>> tasks = new ArrayList<>();
                long t = System.nanoTime();
                for (int[] a : areas.values()) {
                    for (int x = 0; x < 8; x++) {
                        for (int z = 0; z < 8; z++) {
                            int cx = a[0] + x, cz = a[1] + z;
                            tasks.add(pool.submit(() -> generate(w, cx, cz, null)));
                        }
                    }
                }
                for (var f : tasks) f.get();
                best = Math.max(best, tasks.size() / ((System.nanoTime() - t) / 1e9));
                pool.shutdown();
                pool.awaitTermination(1, TimeUnit.MINUTES);
            }
            System.out.printf("BENCH THREADS %2d threads: %.1f chunks/s%n", threads, best);
        }
    }

    private void profile(Map<String, int[]> areas) throws Exception {
        var file = Files.createTempFile("novigen-bench", ".jfr");
        try (Recording rec = new Recording()) {
            rec.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5));
            rec.start();
            for (int round = 0; round < 3; round++) {
                World w = world();
                for (int[] a : areas.values()) for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) generate(w, a[0] + x, a[1] + z, null);
            }
            rec.stop();
            rec.dump(file);
        }
        Map<String, Integer> self = new java.util.HashMap<>();
        Map<String, Integer> incl = new java.util.HashMap<>();
        int total = 0;
        for (var e : RecordingFile.readAllEvents(file)) {
            if (!e.getEventType().getName().equals("jdk.ExecutionSample") || e.getStackTrace() == null) continue;
            List<RecordedFrame> frames = e.getStackTrace().getFrames();
            if (frames.isEmpty()) continue;
            total++;
            self.merge(name(frames.get(0)), 1, Integer::sum);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (RecordedFrame f : frames) {
                String n = name(f);
                if (n.startsWith("Novigen") || n.startsWith("ContinentalNoise") || n.startsWith("PoissonPointNoise")) {
                    if (seen.add(n)) incl.merge(n, 1, Integer::sum);
                }
            }
        }
        Files.deleteIfExists(file);
        int n = total;
        System.out.println("BENCH PROFILE " + n + " samples (generation only, no features)");
        self.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(14)
                .forEach(x -> System.out.printf("BENCH PROFILE self %5.1f%% %s%n", 100.0 * x.getValue() / n, x.getKey()));
        incl.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(30)
                .forEach(x -> System.out.printf("BENCH PROFILE incl %5.1f%% %s%n", 100.0 * x.getValue() / n, x.getKey()));
    }

    private static String name(RecordedFrame f) {
        String type = f.getMethod().getType().getName();
        return type.substring(type.lastIndexOf('.') + 1) + "." + f.getMethod().getName();
    }

    private void hashes(Map<String, int[]> areas) {
        World w = world();
        for (Map.Entry<String, int[]> a : areas.entrySet()) {
            long chunks = 0, columns = 0, heights = 0, biomes = 0, caves = 0;
            for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) chunks = chunks * 31 + hashChunk(generate(w, a.getValue()[0] + x, a.getValue()[1] + z, new long[5]));
            BlockState[] states = new BlockState[HEIGHT];
            for (int stride : new int[] {1, 4, 16, 64}) {
                for (int x = 0; x < 64; x++) {
                    for (int z = 0; z < 64; z++) {
                        int wx = a.getValue()[0] * 16 + x * stride, wz = a.getValue()[1] * 16 + z * stride;
                        NovigenColumns.buildColumn(w.source, null, wx, wz, MIN_Y, HEIGHT, SEA, states, null);
                        for (BlockState s : states) columns = columns * 31 + id(s);
                    }
                }
            }
            NovigenCaveField field = new NovigenCaveField(w.source.getTerrainNoise());
            Random r = new Random(99);
            for (int i = 0; i < 4000; i++) {
                int wx = a.getValue()[0] * 16 + r.nextInt(2000) - 1000, wz = a.getValue()[1] * 16 + r.nextInt(2000) - 1000;
                int ground = 40 + r.nextInt(160);
                for (int y = MIN_Y; y <= ground; y++) caves = caves * 31 + (field.isCave(wx, y, wz, ground, MIN_Y) ? 1 : 0) + 3L * field.fluidAt(wx, y, wz, SEED);
            }
            for (int i = 0; i < 200_000; i++) {
                int wx = r.nextInt(60_000) - 30_000, wz = r.nextInt(60_000) - 30_000;
                if (i % 2 == 0) { wx = a.getValue()[0] * 16 + r.nextInt(600); wz = a.getValue()[1] * 16 + r.nextInt(600); }
                heights = heights * 31 + w.source.heightAt(wx, wz, SEA);
                biomes = biomes * 31 + NovigenColumns.biomeId(w.source.getBiomeAtBlock(wx, wz)).hashCode();
            }
            System.out.printf("BENCH HASH %-10s chunks %016x lodColumns %016x caveField %016x heights %016x biomes %016x%n", a.getKey(), chunks, columns, caves, heights, biomes);
        }
    }
}
