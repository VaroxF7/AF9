package novigen.worldgen;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import novigen.config.NovigenConfig;
import novigen.util.ContinentalNoise;
import novigen.util.NoiseGenerator;
import novigen.util.OpenSimplexNoise;

/**
 * Terrain heights from the GPU, a 256x256-column tile at a time, behind the {@code gpuHeight} setting (off by default).
 *
 * <p>The height is the same function as {@link NovigenTerrain#computeHeight}, ported line for line and checked bit for bit against it on a real GPU
 * (see {@code GpuHeightTileParityTest}), so turning this on does not change the terrain. The CPU still supplies, per column, what the biome layer and the
 * continent point field decide; those are the very calls {@link NovigenBiomeSource#heightAt} makes on the CPU path.
 *
 * <p>Rules that keep it safe: a tile is computed only after {@link #THRESHOLD} columns of it have been asked for (sparse samplers such as far LODs
 * keep using the CPU); any failure (no OpenCL binding, no GPU, a build or run error) switches the GPU off for the rest of the session and the CPU path
 * answers instead; and nothing here touches the server or the world, it only returns numbers. The OpenCL binding is not bundled by Novigen: it is
 * found at run time (the pack's CCVA GPU module nests it), and a missing binding is just "no GPU".
 */
final class GpuHeightService {

    private static final Logger LOGGER = LogUtils.getLogger();

    static final int TILE = 256;
    private static final int MARGIN = 64;
    /** Columns of a tile that must be asked for before the GPU computes the whole tile. */
    private static final int THRESHOLD = 96;
    private static final int MAX_TILES = 24;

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

    private static Backend backend;
    private static Object backendKey;

    /** The height of a column from the GPU, or {@link Integer#MIN_VALUE} when the CPU path must answer. */
    static int tryHeight(NovigenBiomeSource source, int wx, int wz, int seaLevel) {
        if (failed) return Integer.MIN_VALUE;
        try {
            NoiseGenerator noise = source.getTerrainNoise();
            if (!(noise instanceof OpenSimplexNoise)) return Integer.MIN_VALUE;
            int tx = Math.floorDiv(wx, TILE), tz = Math.floorDiv(wz, TILE);
            TileKey key = new TileKey(tx, tz, System.identityHashCode(noise), seaLevel, NovigenConfig.tectonicTerrain,
                    NovigenConfig.archipelagoContinents, NovigenConfig.sparseArchipelagoShare);
            Tile tile;
            synchronized (TILES) {
                tile = TILES.computeIfAbsent(key, k -> new Tile());
            }
            int[] data = tile.heights;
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
            LOGGER.warn("Novigen GPU height is switched off for this session, the CPU computes the terrain: {}", t.toString());
            return Integer.MIN_VALUE;
        }
    }

    private static int[] computeTile(NovigenBiomeSource source, OpenSimplexNoise noise, int x0, int z0, int seaLevel) {
        ContinentalNoise continents = source.getContinents();
        final int offX = NovigenConfig.landmassOffsetX, offZ = NovigenConfig.landmassOffsetZ;
        final int count = TILE * TILE;
        final float[] flats = new float[count], lows = new float[count], floods = new float[count], temps = new float[count], rains = new float[count], raws = new float[count];
        IntStream.range(0, count).parallel().forEach(i -> {
            int wx = x0 + (i % TILE), wz = z0 + (i / TILE);
            flats[i] = source.flatness(wx, wz);
            lows[i] = source.lowland(wx, wz);
            floods[i] = source.flooded(wx, wz);
            double[] climate = source.climateAt(wx, wz);
            temps[i] = (float) climate[0];
            rains[i] = (float) climate[1];
            raws[i] = continents != null ? continents.getValue(wx + offX, wz + offZ) : 0.0f;
        });
        int gx0 = Math.floorDiv(x0 + offX - MARGIN, 16), gz0 = Math.floorDiv(z0 + offZ - MARGIN, 16);
        int gx1 = Math.floorDiv(x0 + TILE + offX + MARGIN, 16) + 1, gz1 = Math.floorDiv(z0 + TILE + offZ + MARGIN, 16) + 1;
        final int gridW = gx1 - gx0 + 1, gridH = gz1 - gz0 + 1;
        final float[] grid = new float[gridW * gridH];
        if (continents != null) {
            IntStream.range(0, gridW * gridH).parallel().forEach(i -> grid[i] = NovigenTerrain.gridContinent(continents, gx0 + (i % gridW), gz0 + (i / gridW)));
        }
        Backend b = backendFor(noise, continents != null);
        long t0 = System.nanoTime();
        int[] heights = b.heights(x0, z0, TILE, seaLevel, flats, lows, floods, temps, rains, raws, grid, gx0, gz0, gridW, offX, offZ);
        TILES_COMPUTED.incrementAndGet();
        if (!announced) {
            announced = true;
            LOGGER.info("Novigen GPU height is on: first {}x{} tile in {} ms on {}", TILE, TILE, (System.nanoTime() - t0) / 1_000_000L, b.deviceName());
        }
        return heights;
    }

    private static synchronized Backend backendFor(OpenSimplexNoise noise, boolean continental) {
        // keyed on the defines themselves, so any setting the kernel bakes in (tectonic style, archipelago type mix...) rebuilds it
        String defines = NovigenGpuConfig.kernelDefines(continental);
        Object key = java.util.List.of(System.identityHashCode(noise), defines);
        if (backend == null || !key.equals(backendKey)) {
            if (backend != null) backend.close();
            backend = new Backend(noise, defines);
            backendKey = key;
        }
        return backend;
    }

    /** The only class here that touches the OpenCL binding, so a missing binding fails inside it (caught above) and not when this service loads. */
    private static final class Backend {
        private final novigen.gpu.GpuDevice device;
        private final novigen.gpu.GpuHeightTile kernel;

        Backend(OpenSimplexNoise noise, String defines) {
            this.device = novigen.gpu.GpuDevice.open();
            if (this.device == null) throw new IllegalStateException("no usable OpenCL GPU");
            this.kernel = new novigen.gpu.GpuHeightTile(this.device, noise, defines);
        }

        String deviceName() {
            return this.device.name();
        }

        synchronized int[] heights(int x0, int z0, int width, int sea, float[] flats, float[] lows, float[] floods, float[] temps, float[] rains, float[] raws,
                float[] grid, int gx0, int gz0, int gridW, int offX, int offZ) {
            return this.kernel.heights(x0, z0, width, sea, flats, lows, floods, temps, rains, raws, grid, gx0, gz0, gridW, offX, offZ);
        }

        void close() {
            try {
                this.kernel.close();
                this.device.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
