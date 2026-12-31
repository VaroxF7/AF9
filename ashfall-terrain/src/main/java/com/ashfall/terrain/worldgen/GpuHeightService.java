package com.ashfall.terrain.worldgen;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Terrain heights from the GPU, a 256x256-column tile at a time, behind the {@code gpuHeight} setting (off by default).
 *
 * <p>The height is the same function as {@link TerraTerrain#computeHeight}, ported line for line and checked bit for bit against it on a real GPU
 * (see {@code GpuHeightTileParityTest}), so turning this on does not change the terrain. The CPU still supplies, per column, what the biome layer and the
 * continent point field decide; those are the very calls {@link TerraBiomeSource#heightAt} makes on the CPU path.
 *
 * <p>Rules that keep it safe: a tile is computed only after {@link #THRESHOLD} columns of it have been asked for (sparse samplers such as far LODs
 * keep using the CPU); any failure (no OpenCL binding, no GPU, a build or run error) switches the GPU off for the rest of the session and the CPU path
 * answers instead; and nothing here touches the server or the world, it only returns numbers. The OpenCL binding is not bundled by Terra: it is
 * found at run time (the pack's CCVA GPU module nests it), and a missing binding is just "no GPU".
 */
final class GpuHeightService {

    private static final Logger LOGGER = LogUtils.getLogger();

    static final int TILE = 256;
    private static final int MARGIN = 64;
    /** Columns of a tile that must be asked for before the GPU computes the whole tile. */
    private static final int THRESHOLD = 96;
    private static final int MAX_TILES = 192; // SeedGen fills keep a few tiles per worker thread (256 KB each)

    private GpuHeightService() {}

    private static final AtomicInteger TILES_COMPUTED = new AtomicInteger();

    /** Tiles the GPU has computed so far (a test proves the GPU path really ran). */
    static int tilesComputed() {
        return TILES_COMPUTED.get();
    }

    /** True once the GPU was given up for this session. */
    static boolean hasFailed() {
        return failed;
    }

    /** Forgets cached tiles (tests that change the world). */
    static void clear() {
        synchronized (TILES) {
            TILES.clear();
        }
    }

    private static volatile boolean failed;
    private static volatile boolean announced;

    private static final class Tile {
        final AtomicInteger asked = new AtomicInteger();
        volatile int[] heights;
        boolean computing;
    }

    private record TileKey(int tx, int tz, int noiseId, int sea, boolean tectonic, boolean archipelago, float sparseShare) {}

    private static final Map<TileKey, Tile> TILES = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<TileKey, Tile> eldest) {
            return size() > MAX_TILES;
        }
    };

    /** Several terrains can ask at once, so the kernels of the last few are kept (see GpuBiomeService). */
    private static final int MAX_BACKENDS = 6;
    private static final java.util.LinkedHashMap<Object, Backend> BACKENDS = new java.util.LinkedHashMap<>(16, 0.75f, true);

    private static final class BackendClosed extends RuntimeException {
        BackendClosed() {
            super("GPU height kernels were closed", null, false, false);
        }
    }

    /** The height of a column from the GPU, or {@link Integer#MIN_VALUE} when the CPU path must answer. */
    static int tryHeight(TerraBiomeSource source, int wx, int wz, int seaLevel) {
        if (failed) return Integer.MIN_VALUE;
        try {
            NoiseGenerator noise = source.getTerrainNoise();
            if (!(noise instanceof OpenSimplexNoise)) return Integer.MIN_VALUE;
            if (source.onRockHill(wx, wz, seaLevel)) return Integer.MIN_VALUE; // nor the hills of rock
            int tx = Math.floorDiv(wx, TILE), tz = Math.floorDiv(wz, TILE);
            if (source.ownLandReaches(tx * TILE, tz * TILE, TILE, TILE)) return Integer.MIN_VALUE; // the kernel knows neither the Arctic nor the Acidic Plain
            TileKey key = new TileKey(tx, tz, System.identityHashCode(noise), seaLevel, TerraConfig.tectonicTerrain,
                    TerraConfig.archipelagoContinents, TerraConfig.sparseArchipelagoShare);
            Tile tile;
            synchronized (TILES) {
                tile = TILES.computeIfAbsent(key, k -> new Tile());
            }
            int[] data = tile.heights;
            if (data == null && TerraBiomeSource.gpuHeightOnThisThread()) {
                // a SeedGen worker asks for whole areas: compute the tile now (waiting for a thread that is already on it)
                ensure(source, (OpenSimplexNoise) noise, tile, tx, tz, seaLevel);
                data = tile.heights;
                if (data == null) return Integer.MIN_VALUE;
            }
            if (data == null) {
                if (tile.asked.incrementAndGet() < THRESHOLD) return Integer.MIN_VALUE;
                boolean mine = false;
                synchronized (tile) {
                    if (tile.heights != null) data = tile.heights;
                    else if (tile.computing) return Integer.MIN_VALUE; // another thread is on it: do not queue behind it, ask the CPU
                    else {
                        tile.computing = true;
                        mine = true;
                    }
                }
                if (mine) {
                    try {
                        data = computeTile(source, (OpenSimplexNoise) noise, tx * TILE, tz * TILE, seaLevel);
                        tile.heights = data;
                    } finally {
                        synchronized (tile) {
                            tile.computing = false;
                        }
                    }
                }
            }
            return data[(wz - tz * TILE) * TILE + (wx - tx * TILE)];
        } catch (Throwable t) {
            failed = true;
            LOGGER.warn("Terra GPU height is switched off for this session, the CPU computes the terrain: {}", t.toString());
            return Integer.MIN_VALUE;
        }
    }

    /** Makes sure the tile is computed, waiting for another thread that is already computing it. */
    private static void ensure(TerraBiomeSource source, OpenSimplexNoise noise, Tile tile, int tx, int tz, int seaLevel) throws InterruptedException {
        synchronized (tile) {
            while (tile.computing) tile.wait();
            if (tile.heights != null) return;
            tile.computing = true;
        }
        try {
            tile.heights = computeTile(source, noise, tx * TILE, tz * TILE, seaLevel);
        } finally {
            synchronized (tile) {
                tile.computing = false;
                tile.notifyAll();
            }
        }
    }

    /** Computes every tile that covers the area (x0, z0, w x h blocks), so the heights asked for next come from the GPU. Never throws. */
    static void prefetch(TerraBiomeSource source, int x0, int z0, int w, int h, int seaLevel) {
        if (failed) return;
        try {
            NoiseGenerator noise = source.getTerrainNoise();
            if (!(noise instanceof OpenSimplexNoise)) return;
            for (int tz = Math.floorDiv(z0, TILE); tz <= Math.floorDiv(z0 + h - 1, TILE); tz++) {
                for (int tx = Math.floorDiv(x0, TILE); tx <= Math.floorDiv(x0 + w - 1, TILE); tx++) {
                    if (source.ownLandReaches(tx * TILE, tz * TILE, TILE, TILE)) continue;
                    TileKey key = new TileKey(tx, tz, System.identityHashCode(noise), seaLevel, TerraConfig.tectonicTerrain, TerraConfig.archipelagoContinents,
                            TerraConfig.sparseArchipelagoShare);
                    Tile tile;
                    synchronized (TILES) {
                        tile = TILES.computeIfAbsent(key, k -> new Tile());
                    }
                    ensure(source, (OpenSimplexNoise) noise, tile, tx, tz, seaLevel);
                }
            }
        } catch (Throwable t) {
            failed = true;
            LOGGER.warn("Terra GPU height is switched off for this session, the CPU computes the terrain: {}", t.toString());
        }
    }

    private static int[] computeTile(TerraBiomeSource source, OpenSimplexNoise noise, int x0, int z0, int seaLevel) {
        ContinentalNoise continents = source.getContinents();
        final int offX = TerraConfig.landmassOffsetX, offZ = TerraConfig.landmassOffsetZ;
        final int count = TILE * TILE;
        final float[] flats = new float[count], lows = new float[count], floods = new float[count], terr = new float[count], dunes = new float[count], temps = new float[count], rains = new float[count], raws = new float[count];
        // flatness, lowland, flooded and terraced are cheap (bilinear over a coarse grid of biome picks) and need the biome registry: CPU
        IntStream.range(0, count).parallel().forEach(i -> {
            int wx = x0 + (i % TILE), wz = z0 + (i / TILE);
            flats[i] = source.flatness(wx, wz);
            lows[i] = source.lowland(wx, wz);
            floods[i] = source.flooded(wx, wz);
            terr[i] = source.terraced(wx, wz);
            dunes[i] = source.dunes(wx, wz);
        });
        int gx0 = Math.floorDiv(x0 + offX - MARGIN, 16), gz0 = Math.floorDiv(z0 + offZ - MARGIN, 16);
        int gx1 = Math.floorDiv(x0 + TILE + offX + MARGIN, 16) + 1, gz1 = Math.floorDiv(z0 + TILE + offZ + MARGIN, 16) + 1;
        final int gridW = gx1 - gx0 + 1, gridH = gz1 - gz0 + 1;
        float[] gridOut = new float[gridW * gridH];
        Backend b = backendFor(noise, source, continents);
        for (int attempt = 0; ; attempt++) {
            try {
                return computeTileOn(b, source, noise, continents, x0, z0, seaLevel, offX, offZ, count, flats, lows, floods, terr, dunes, temps, rains, raws, gx0, gz0, gridW, gridH, gridOut);
            } catch (BackendClosed closed) {
                if (attempt >= 3) throw new IllegalStateException("GPU height kernels kept being closed", closed);
                b = backendFor(noise, source, continents);
            }
        }
    }

    private static int[] computeTileOn(Backend b, TerraBiomeSource source, OpenSimplexNoise noise, ContinentalNoise continents, int x0, int z0, int seaLevel, int offX, int offZ, int count,
            float[] flats, float[] lows, float[] floods, float[] terr, float[] dunes, float[] temps, float[] rains, float[] raws, int gx0, int gz0, int gridW, int gridH, float[] gridOut) {
        // temperature, rain, the raw continent value and the blurred continent grid: on the GPU too (bit-equal to the CPU, see the parity tests),
        // and when that fails for a tile the CPU computes the very same numbers
        if (!b.prepOnGpu(x0, z0, TILE, offX, offZ, gx0, gz0, gridW, gridH, temps, rains, raws, gridOut)) {
            IntStream.range(0, count).parallel().forEach(i -> {
                int wx = x0 + (i % TILE), wz = z0 + (i / TILE);
                double[] climate = source.climateAt(wx, wz);
                temps[i] = (float) climate[0];
                rains[i] = (float) climate[1];
                raws[i] = continents != null ? continents.getValue(wx + offX, wz + offZ) : 0.0f;
            });
            if (continents != null) {
                IntStream.range(0, gridW * gridH).parallel().forEach(i -> gridOut[i] = TerraTerrain.gridContinent(continents, gx0 + (i % gridW), gz0 + (i / gridW)));
            }
        }
        final float[] grid = gridOut;
        long t0 = System.nanoTime();
        int[] heights = b.heights(x0, z0, TILE, seaLevel, flats, lows, floods, terr, dunes, temps, rains, raws, TerraRivers.columns(noise, continents, x0, z0, TILE, TILE), grid, gx0, gz0, gridW, offX, offZ);
        TILES_COMPUTED.incrementAndGet();
        if (!announced) {
            announced = true;
            LOGGER.info("Terra GPU height is on: first {}x{} tile in {} ms on {}", TILE, TILE, (System.nanoTime() - t0) / 1_000_000L, b.deviceName());
        }
        return heights;
    }

    private static synchronized Backend backendFor(OpenSimplexNoise noise, TerraBiomeSource source, ContinentalNoise continents) {
        // keyed on the defines themselves, so any setting the kernel bakes in (tectonic style, archipelago type mix...) rebuilds it
        String defines = TerraGpuConfig.kernelDefines(continents != null);
        Object key = java.util.List.of(System.identityHashCode(noise), System.identityHashCode(continents), System.identityHashCode(source.gpuClimateNoise()), defines,
                java.util.Arrays.toString(TerraBiomeSource.gpuClimateParams()));
        Backend b = BACKENDS.get(key);
        if (b == null) {
            b = new Backend(noise, source, continents, defines);
            BACKENDS.put(key, b);
            var it = BACKENDS.entrySet().iterator();
            while (BACKENDS.size() > MAX_BACKENDS && it.hasNext()) {
                Backend eldest = it.next().getValue();
                if (eldest == b) continue;
                it.remove();
                eldest.close(); // waits for a call that is still running on it
            }
        }
        return b;
    }

    /** The only class here that touches the OpenCL binding, so a missing binding fails inside it (caught above) and not when this service loads. */
    private static final class Backend {
        private final com.ashfall.terrain.gpu.GpuDevice device;
        private final com.ashfall.terrain.gpu.GpuHeightTile kernel;
        private final com.ashfall.terrain.gpu.GpuContinent continentKernel;
        private final com.ashfall.terrain.gpu.GpuClimate climateKernel;
        private boolean prepFailureLogged;
        private boolean closed;

        Backend(OpenSimplexNoise noise, TerraBiomeSource source, ContinentalNoise continents, String defines) {
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                this.device = com.ashfall.terrain.gpu.GpuDevice.shared();
                if (this.device == null) throw new IllegalStateException("no usable OpenCL GPU");
                this.kernel = new com.ashfall.terrain.gpu.GpuHeightTile(this.device, noise, defines);
                com.ashfall.terrain.gpu.GpuContinent c = null;
                com.ashfall.terrain.gpu.GpuClimate cl = null;
                try {
                    c = continents != null ? new com.ashfall.terrain.gpu.GpuContinent(this.device, continents) : null;
                    cl = new com.ashfall.terrain.gpu.GpuClimate(this.device, source.gpuClimateNoise(), TerraBiomeSource.gpuClimateParams());
                } catch (Throwable t) {
                    LOGGER.warn("Terra GPU: the continent and climate kernels did not build, the CPU supplies those inputs: {}", t.toString());
                    c = null;
                    cl = null;
                }
                this.continentKernel = c;
                this.climateKernel = cl;
            }
        }

        /** Fills temps, rains, raws and grid from the GPU; false (nothing usable written) when that is not possible for this tile. */
        synchronized boolean prepOnGpu(int x0, int z0, int width, int offX, int offZ, int gx0, int gz0, int gridW, int gridH, float[] temps, float[] rains, float[] raws,
                float[] grid) {
            if (this.closed) throw new BackendClosed();
            if (this.climateKernel == null) return false;
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                try {
                    double[] climate = this.climateKernel.climate(x0, z0, width, width);
                    float[] raw = this.continentKernel != null ? this.continentKernel.values(x0 + offX, z0 + offZ, width, width) : null;
                    float[] g = this.continentKernel != null ? this.continentKernel.grid(gx0, gz0, gridW, gridH) : null;
                    int n = width * width;
                    for (int i = 0; i < n; i++) {
                        temps[i] = (float) climate[i * 4];
                        rains[i] = (float) climate[i * 4 + 1];
                        raws[i] = raw != null ? raw[i] : 0.0f;
                    }
                    if (g != null) System.arraycopy(g, 0, grid, 0, g.length);
                    return true;
                } catch (Throwable t) {
                    if (!this.prepFailureLogged) {
                        this.prepFailureLogged = true;
                        LOGGER.info("Terra GPU: a tile's inputs were not exact on the GPU, the CPU computed them ({})", t.toString());
                    }
                    return false;
                }
            }
        }

        String deviceName() {
            return this.device.name();
        }

        synchronized int[] heights(int x0, int z0, int width, int sea, float[] flats, float[] lows, float[] floods, float[] terr, float[] dunes, float[] temps, float[] rains, float[] raws,
                float[] rivers, float[] grid, int gx0, int gz0, int gridW, int offX, int offZ) {
            if (this.closed) throw new BackendClosed();
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                return this.kernel.heights(x0, z0, width, sea, flats, lows, floods, terr, dunes, temps, rains, raws, rivers, grid, gx0, gz0, gridW, offX, offZ);
            }
        }

        synchronized void close() {
            if (this.closed) return;
            this.closed = true;
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                try {
                    if (this.continentKernel != null) this.continentKernel.close();
                    if (this.climateKernel != null) this.climateKernel.close();
                    this.kernel.close();
                    this.device.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
