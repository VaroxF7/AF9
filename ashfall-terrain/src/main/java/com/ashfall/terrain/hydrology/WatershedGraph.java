package com.ashfall.terrain.hydrology;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.ashfall.terrain.api.HydrologyKind;
import com.ashfall.terrain.api.HydrologySample;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;
import com.ashfall.terrain.worldgen.AshfallTerrain;

/**
 * Clean-room deterministic macro-tile watershed solver.
 *
 * <p>Operates on 512x512-block macro-tiles sampled on a 4-block hydrological grid (128x128 interior cells)
 * padded by a 16-cell (64-block) halo border so drainage networks remain continuous across tile boundaries.
 *
 * <p>Pipeline per tile (classical DEM hydrology, 100% original implementation):
 * <ol>
 *   <li>Sample analytical terrain heights from {@link AshfallTerrain#computeHeight}.</li>
 *   <li>Run Priority-Flood depression filling (min-heap seeded from perimeter and sea-level cells)
 *       to identify enclosed mountain basins for alpine lakes and produce a strictly cycle-free drainage order.</li>
 *   <li>Compute D8 steepest descent (8-way compass) and D-inf smoothed flow direction vectors.</li>
 *   <li>Accumulate upstream catchment discharge in descending topological order.</li>
 *   <li>Classify streams, rivers, alpine lakes, and steep-drop waterfalls/cascades, exposing immutable
 *       lock-free tile snapshots in a bounded per-seed LRU cache.</li>
 * </ol>
 */
public final class WatershedGraph {

    /** Macro-tile width in blocks (512x512). */
    public static final int TILE_SIZE = 512;
    /** Hydrological grid cell spacing in blocks. */
    public static final int CELL_STEP = 4;
    /** Interior hydrological cells per tile side (512 / 4 = 128). */
    public static final int GRID_SIZE = TILE_SIZE / CELL_STEP;
    /** Halo padding in cells on each side (16 cells = 64 blocks). */
    public static final int HALO_CELLS = 16;
    /** Total grid dimension including halo (128 + 32 = 160). */
    public static final int TOTAL_GRID = GRID_SIZE + HALO_CELLS * 2;
    /** Maximum cached macro-tiles per world seed. */
    public static final int MAX_TILES_PER_SEED = 64;

    /** Minimum accumulated catchment cells to form a downhill stream. */
    public static final float STREAM_THRESHOLD = 16.0f;
    /** Minimum accumulated catchment cells to widen into a highland river. */
    public static final float RIVER_THRESHOLD = 96.0f;
    /** Minimum elevation drop over one 4-block cell step to trigger a waterfall/cascade. */
    public static final int WATERFALL_MIN_DROP = 3;
    /** Minimum flooded depression cells required to form an alpine lake. */
    public static final int MIN_ALPINE_LAKE_CELLS = 4;

    /** 8-way compass offsets: 0=N, 1=NE, 2=E, 3=SE, 4=S, 5=SW, 6=W, 7=NW. */
    public static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
    public static final int[] DZ = {-1, -1, 0, 1, 1, 1, 0, -1};
    private static final float INV_SQRT2 = (float) (1.0 / Math.sqrt(2.0));
    public static final float[] UNIT_DX = {0f, INV_SQRT2, 1f, INV_SQRT2, 0f, -INV_SQRT2, -1f, -INV_SQRT2};
    public static final float[] UNIT_DZ = {-1f, -INV_SQRT2, 0f, INV_SQRT2, 1f, INV_SQRT2, 0f, -INV_SQRT2};
    private static final float[] STEP_DIST = {1f, (float) Math.sqrt(2.0), 1f, (float) Math.sqrt(2.0), 1f, (float) Math.sqrt(2.0), 1f, (float) Math.sqrt(2.0)};

    /** Functional elevation provider so unit tests can also validate WatershedGraph on synthetic DEMs. */
    @FunctionalInterface
    public interface HeightSampler {
        int sampleHeight(int blockX, int blockZ);
    }

    private static final ConcurrentHashMap<Long, SeedCache> SEED_CACHES = new ConcurrentHashMap<>();

    private WatershedGraph() {}

    /**
     * Thread-safe, lock-free on cache hit hydrological query at world block {@code (blockX, blockZ)}.
     */
    public static HydrologySample sampleBlock(long seed, int blockX, int blockZ, int seaLevel) {
        WatershedTile tile = getOrBuildTile(seed, Math.floorDiv(blockX, TILE_SIZE), Math.floorDiv(blockZ, TILE_SIZE), seaLevel);
        return tile.sampleBlock(blockX, blockZ);
    }

    /**
     * Retrieves or deterministically builds the immutable 512x512 {@link WatershedTile} for {@code (tileX, tileZ)}.
     */
    public static WatershedTile getOrBuildTile(long seed, int tileX, int tileZ, int seaLevel) {
        SeedCache cache = SEED_CACHES.computeIfAbsent(seed, SeedCache::new);
        return cache.getOrCompute(tileX, tileZ, seaLevel, null);
    }

    /**
     * Retrieves or deterministically builds the immutable 512x512 {@link WatershedTile} for {@code (tileX, tileZ)}
     * using the live world generator's exact {@link HeightSampler} (including biome flatness and world preset mode).
     */
    public static WatershedTile getOrBuildTile(long seed, int tileX, int tileZ, int seaLevel, HeightSampler heightSampler) {
        SeedCache cache = SEED_CACHES.computeIfAbsent(seed, SeedCache::new);
        return cache.getOrCompute(tileX, tileZ, seaLevel, heightSampler);
    }

    /**
     * Builds a standalone {@link WatershedTile} from any {@link HeightSampler} (useful for deterministic testing).
     */
    public static WatershedTile buildTile(long seed, int tileX, int tileZ, int seaLevel, HeightSampler heightSampler) {
        return computeTile(seed, tileX, tileZ, seaLevel, heightSampler);
    }

    /** Clears all cached watershed tiles (for tests or world reload). */
    public static void clearCache() {
        SEED_CACHES.clear();
    }

    // ------------------------------------------------------------------ Per-seed bounded LRU cache

    private static final class SeedCache {
        final long seed;
        final NoiseGenerator terrainNoise;
        final ContinentalNoise continents;
        /** Lock-free read table backed by synchronized LRU eviction order and single-flight deduplication. */
        final ConcurrentHashMap<Long, WatershedTile> fastMap = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<WatershedTile>> inFlight = new ConcurrentHashMap<>();
        final LinkedHashMap<Long, WatershedTile> lru = new LinkedHashMap<>(MAX_TILES_PER_SEED + 1, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, WatershedTile> eldest) {
                if (size() > MAX_TILES_PER_SEED) {
                    fastMap.remove(eldest.getKey());
                    return true;
                }
                return false;
            }
        };

        SeedCache(long seed) {
            this.seed = seed;
            this.terrainNoise = new OpenSimplexNoise(seed);
            this.continents = new ContinentalNoise(seed);
        }

        WatershedTile getOrCompute(int tileX, int tileZ, int seaLevel, HeightSampler customSampler) {
            long key = packTileKey(tileX, tileZ, seaLevel, customSampler != null);
            WatershedTile existing = fastMap.get(key);
            if (existing != null) {
                return existing;
            }
            java.util.concurrent.CompletableFuture<WatershedTile> own = new java.util.concurrent.CompletableFuture<>();
            java.util.concurrent.CompletableFuture<WatershedTile> prior = inFlight.putIfAbsent(key, own);
            if (prior != null) {
                return prior.join();
            }
            try {
                HeightSampler effective = customSampler != null
                        ? customSampler
                        : (wx, wz) -> AshfallTerrain.computeHeight(terrainNoise, continents, wx, wz, seaLevel);
                WatershedTile built = computeTile(seed, tileX, tileZ, seaLevel, effective);
                fastMap.put(key, built);
                synchronized (lru) {
                    lru.put(key, built);
                }
                own.complete(built);
                return built;
            } catch (Throwable t) {
                own.completeExceptionally(t);
                throw t;
            } finally {
                inFlight.remove(key, own);
            }
        }

        private static long packTileKey(int tileX, int tileZ, int seaLevel, boolean customHeightMode) {
            long a = (tileX & 0x1FFFFFFL);
            long b = (tileZ & 0x1FFFFFFL);
            long s = (seaLevel & 0xFFFL);
            long m = customHeightMode ? 1L : 0L;
            return (m << 62) | (s << 50) | (a << 25) | b;
        }
    }

    // ------------------------------------------------------------------ Clean-Room DEM Watershed Solver

    private static WatershedTile computeTile(long seed, int tileX, int tileZ, int seaLevel, HeightSampler heightSampler) {
        final int n = TOTAL_GRID;
        final int count = n * n;
        final int originX = tileX * TILE_SIZE - HALO_CELLS * CELL_STEP;
        final int originZ = tileZ * TILE_SIZE - HALO_CELLS * CELL_STEP;

        // 1. Sample raw elevation grid
        final int[] rawElev = new int[count];
        for (int gz = 0; gz < n; gz++) {
            int wz = originZ + gz * CELL_STEP + (CELL_STEP / 2);
            int row = gz * n;
            for (int gx = 0; gx < n; gx++) {
                int wx = originX + gx * CELL_STEP + (CELL_STEP / 2);
                rawElev[row + gx] = heightSampler.sampleHeight(wx, wz);
            }
        }

        // 2. Priority-Flood depression filling (guarantees monotonic drainage & identifies enclosed basins)
        final int[] filledElev = new int[count];
        final int[] fillOrder = new int[count];
        final boolean[] visited = new boolean[count];
        final boolean[] isDepression = new boolean[count];

        IntMinHeap heap = new IntMinHeap(count);
        for (int gz = 0; gz < n; gz++) {
            int row = gz * n;
            for (int gx = 0; gx < n; gx++) {
                int idx = row + gx;
                boolean onBorder = gx == 0 || gz == 0 || gx == n - 1 || gz == n - 1;
                if (onBorder || rawElev[idx] <= seaLevel) {
                    visited[idx] = true;
                    filledElev[idx] = Math.max(rawElev[idx], seaLevel);
                    heap.push(idx, filledElev[idx]);
                }
            }
        }

        int popRank = 0;
        final int[] popSequence = new int[count];
        while (!heap.isEmpty()) {
            int curr = heap.pop();
            int currH = filledElev[curr];
            fillOrder[curr] = popRank;
            popSequence[popRank++] = curr;

            int cx = curr % n;
            int cz = curr / n;
            for (int dir = 0; dir < 8; dir++) {
                int nx = cx + DX[dir];
                int nz = cz + DZ[dir];
                if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                int nIdx = nz * n + nx;
                if (visited[nIdx]) continue;
                visited[nIdx] = true;
                int nh = rawElev[nIdx];
                if (nh < currH) {
                    filledElev[nIdx] = currH;
                    if (currH > seaLevel + 4) {
                        isDepression[nIdx] = true;
                    }
                } else {
                    filledElev[nIdx] = nh;
                }
                heap.push(nIdx, filledElev[nIdx]);
            }
        }

        // 3. Filter alpine lake basins (connected components of depressions with >= MIN_ALPINE_LAKE_CELLS and depth >= 2)
        final boolean[] alpineLake = new boolean[count];
        final boolean[] compSeen = new boolean[count];
        final int[] bfsQueue = new int[count];
        for (int idx = 0; idx < count; idx++) {
            if (!isDepression[idx] || compSeen[idx]) continue;
            int head = 0, tail = 0;
            bfsQueue[tail++] = idx;
            compSeen[idx] = true;
            int maxDepth = 0;
            while (head < tail) {
                int c = bfsQueue[head++];
                int d = filledElev[c] - rawElev[c];
                if (d > maxDepth) maxDepth = d;
                int cx = c % n;
                int cz = c / n;
                for (int dir = 0; dir < 8; dir += 2) { // 4-connected lake basins look cleaner
                    int nx = cx + DX[dir];
                    int nz = cz + DZ[dir];
                    if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                    int nIdx = nz * n + nx;
                    if (isDepression[nIdx] && !compSeen[nIdx] && filledElev[nIdx] == filledElev[idx]) {
                        compSeen[nIdx] = true;
                        bfsQueue[tail++] = nIdx;
                    }
                }
            }
            if (tail >= MIN_ALPINE_LAKE_CELLS && maxDepth >= 2) {
                for (int k = 0; k < tail; k++) {
                    alpineLake[bfsQueue[k]] = true;
                }
            }
        }

        // 4. D8 steepest descent (strictly acyclic via fillOrder tie-breaking) + D-inf smoothed direction
        final byte[] flowDir = new byte[count];
        final int[] downstreamIdx = new int[count];
        final float[] flowVecX = new float[count];
        final float[] flowVecZ = new float[count];
        Arrays.fill(flowDir, (byte) -1);
        Arrays.fill(downstreamIdx, -1);

        for (int gz = 1; gz < n - 1; gz++) {
            int row = gz * n;
            for (int gx = 1; gx < n - 1; gx++) {
                int idx = row + gx;
                if (rawElev[idx] <= seaLevel) continue;
                int h = filledElev[idx];
                int order = fillOrder[idx];

                int bestDir = -1;
                int bestNeighbor = -1;
                float bestSlope = -1.0f;
                int bestOrder = order;

                // Also accumulate D-inf downhill gradient components
                float vx = 0.0f;
                float vz = 0.0f;

                for (int dir = 0; dir < 8; dir++) {
                    int nIdx = (gz + DZ[dir]) * n + (gx + DX[dir]);
                    int nh = filledElev[nIdx];
                    int nOrder = fillOrder[nIdx];
                    if (nh > h) continue;
                    if (nh == h && nOrder >= order) continue;

                    float drop = (h - nh);
                    float slope = drop / STEP_DIST[dir];
                    if (drop > 0.0f) {
                        vx += UNIT_DX[dir] * slope;
                        vz += UNIT_DZ[dir] * slope;
                    }
                    if (slope > bestSlope || (slope == bestSlope && nOrder < bestOrder)) {
                        bestSlope = slope;
                        bestDir = dir;
                        bestNeighbor = nIdx;
                        bestOrder = nOrder;
                    }
                }

                if (bestDir >= 0) {
                    flowDir[idx] = (byte) bestDir;
                    downstreamIdx[idx] = bestNeighbor;
                    float mag = (float) Math.hypot(vx, vz);
                    if (mag > 1e-4f) {
                        // Blend D-inf gradient (70%) with D8 direction (30%) for smooth natural vectors
                        float bx = (vx / mag) * 0.7f + UNIT_DX[bestDir] * 0.3f;
                        float bz = (vz / mag) * 0.7f + UNIT_DZ[bestDir] * 0.3f;
                        float bMag = (float) Math.hypot(bx, bz);
                        flowVecX[idx] = bMag > 1e-4f ? bx / bMag : UNIT_DX[bestDir];
                        flowVecZ[idx] = bMag > 1e-4f ? bz / bMag : UNIT_DZ[bestDir];
                    } else {
                        flowVecX[idx] = UNIT_DX[bestDir];
                        flowVecZ[idx] = UNIT_DZ[bestDir];
                    }
                }
            }
        }

        // 5. Flow accumulation in reverse popSequence (strictly descending filledElev, then descending fillOrder)
        final float[] discharge = new float[count];
        Arrays.fill(discharge, 1.0f);
        for (int i = popRank - 1; i >= 0; i--) {
            int curr = popSequence[i];
            int down = downstreamIdx[curr];
            if (down >= 0) {
                discharge[down] += discharge[curr];
            }
        }

        // 6. Enforce strictly non-increasing carved water surface elevation downstream along channels
        final int[] waterY = new int[count];
        final int[] bedY = new int[count];
        final byte[] kind = new byte[count];
        final boolean[] cascade = new boolean[count];
        Arrays.fill(waterY, Integer.MIN_VALUE);
        Arrays.fill(bedY, Integer.MIN_VALUE);

        for (int i = 0; i < popRank; i++) {
            int idx = popSequence[i];
            if (rawElev[idx] <= seaLevel) continue;

            if (alpineLake[idx]) {
                kind[idx] = HydrologyKind.ALPINE_LAKE.code();
                waterY[idx] = filledElev[idx];
                bedY[idx] = Math.min(rawElev[idx], filledElev[idx] - 1);
                continue;
            }

            float q = discharge[idx];
            if (q < STREAM_THRESHOLD) continue;

            int down = downstreamIdx[idx];
            int downElev = down >= 0 ? filledElev[down] : seaLevel;
            int drop = filledElev[idx] - downElev;

            // Incise stream slightly into local terrain (1 block for streams, 2 blocks for mountain rivers)
            int incision = q >= RIVER_THRESHOLD ? 2 : 1;
            int wy = Math.max(seaLevel, filledElev[idx] - (incision - 1));
            // Guarantee water surface never rises downstream: waterY[idx] >= waterY[down]
            if (down >= 0 && waterY[down] != Integer.MIN_VALUE && wy < waterY[down]) {
                wy = waterY[down];
            }

            int depth = q >= RIVER_THRESHOLD ? 2 : 1;
            if (drop >= WATERFALL_MIN_DROP) {
                kind[idx] = HydrologyKind.WATERFALL.code();
                cascade[idx] = true;
                waterY[idx] = wy;
                bedY[idx] = Math.max(seaLevel - 2, downElev - 1);
            } else if (q >= RIVER_THRESHOLD) {
                kind[idx] = HydrologyKind.RIVER.code();
                waterY[idx] = wy;
                bedY[idx] = Math.max(seaLevel - 3, wy - depth);
            } else {
                kind[idx] = HydrologyKind.STREAM.code();
                waterY[idx] = wy;
                bedY[idx] = Math.max(seaLevel - 2, wy - depth);
            }
        }

        // 7. Extract compact 128x128 interior tile snapshot (discarding halo arrays)
        final int interiorCount = GRID_SIZE * GRID_SIZE;
        final int[] outWaterY = new int[interiorCount];
        final int[] outBedY = new int[interiorCount];
        final byte[] outKind = new byte[interiorCount];
        final byte[] outFlowDir = new byte[interiorCount];
        final float[] outFlowX = new float[interiorCount];
        final float[] outFlowZ = new float[interiorCount];
        final float[] outDischarge = new float[interiorCount];
        final boolean[] outCascade = new boolean[interiorCount];

        for (int iz = 0; iz < GRID_SIZE; iz++) {
            int srcRow = (iz + HALO_CELLS) * n + HALO_CELLS;
            int dstRow = iz * GRID_SIZE;
            for (int ix = 0; ix < GRID_SIZE; ix++) {
                int s = srcRow + ix;
                int d = dstRow + ix;
                outWaterY[d] = waterY[s];
                outBedY[d] = bedY[s];
                outKind[d] = kind[s];
                outFlowDir[d] = alpineLake[s] ? (byte) -1 : flowDir[s];
                outFlowX[d] = alpineLake[s] ? 0.0f : flowVecX[s];
                outFlowZ[d] = alpineLake[s] ? 0.0f : flowVecZ[s];
                outDischarge[d] = discharge[s];
                outCascade[d] = cascade[s];
            }
        }

        return new WatershedTile(seed, tileX, tileZ, seaLevel,
                outWaterY, outBedY, outKind, outFlowDir, outFlowX, outFlowZ, outDischarge, outCascade);
    }

    // ------------------------------------------------------------------ Immutable Macro-Tile Snapshot

    /**
     * Immutable, thread-safe 512x512 hydrological tile snapshot.
     */
    public static final class WatershedTile {
        private final long seed;
        private final int tileX;
        private final int tileZ;
        private final int seaLevel;
        private final int[] waterY;
        private final int[] bedY;
        private final byte[] kind;
        private final byte[] flowDir;
        private final float[] flowX;
        private final float[] flowZ;
        private final float[] discharge;
        private final boolean[] cascade;

        WatershedTile(
                long seed, int tileX, int tileZ, int seaLevel,
                int[] waterY, int[] bedY, byte[] kind, byte[] flowDir,
                float[] flowX, float[] flowZ, float[] discharge, boolean[] cascade) {
            this.seed = seed;
            this.tileX = tileX;
            this.tileZ = tileZ;
            this.seaLevel = seaLevel;
            this.waterY = waterY;
            this.bedY = bedY;
            this.kind = kind;
            this.flowDir = flowDir;
            this.flowX = flowX;
            this.flowZ = flowZ;
            this.discharge = discharge;
            this.cascade = cascade;
        }

        public long seed() { return seed; }
        public int tileX() { return tileX; }
        public int tileZ() { return tileZ; }
        public int seaLevel() { return seaLevel; }

        /** Direct grid-cell query for cell {@code (cx, cz)} in {@code [0, GRID_SIZE)}. */
        public HydrologySample sampleCell(int cx, int cz) {
            if (cx < 0 || cz < 0 || cx >= GRID_SIZE || cz >= GRID_SIZE) {
                return HydrologySample.NONE;
            }
            int idx = cz * GRID_SIZE + cx;
            byte k = kind[idx];
            if (k == 0) {
                return HydrologySample.NONE;
            }
            return new HydrologySample(
                    HydrologyKind.fromCode(k),
                    waterY[idx],
                    bedY[idx],
                    flowDir[idx],
                    flowX[idx],
                    flowZ[idx],
                    discharge[idx],
                    cascade[idx]);
        }

        /**
         * Block-resolution hydrological query inside this tile, applying smooth sub-cell channel width
         * so streams and waterfalls have organic block-by-block contours without 4x4 grid artifacts.
         */
        public HydrologySample sampleBlock(int blockX, int blockZ) {
            int localX = blockX - tileX * TILE_SIZE;
            int localZ = blockZ - tileZ * TILE_SIZE;
            int cx = Math.floorDiv(localX, CELL_STEP);
            int cz = Math.floorDiv(localZ, CELL_STEP);
            if (cx < 0 || cz < 0 || cx >= GRID_SIZE || cz >= GRID_SIZE) {
                return HydrologySample.NONE;
            }

            int idx = cz * GRID_SIZE + cx;
            byte k = kind[idx];
            if (k == HydrologyKind.ALPINE_LAKE.code()) {
                return sampleCell(cx, cz);
            }

            // Check this cell and immediate neighbors to support smooth sub-cell stream/river widths
            int bestIdx = -1;
            float bestDistSq = Float.MAX_VALUE;
            float bestHalfWidth = 0.0f;

            for (int dz = -1; dz <= 1; dz++) {
                int nz = cz + dz;
                if (nz < 0 || nz >= GRID_SIZE) continue;
                int row = nz * GRID_SIZE;
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = cx + dx;
                    if (nx < 0 || nx >= GRID_SIZE) continue;
                    int nIdx = row + nx;
                    byte nk = kind[nIdx];
                    if (nk == 0 || nk == HydrologyKind.ALPINE_LAKE.code()) continue;

                    float q = discharge[nIdx];
                    float halfW = nk == HydrologyKind.RIVER.code()
                            ? Math.min(3.4f, 2.0f + (float) Math.sqrt(q - RIVER_THRESHOLD) * 0.08f)
                            : (nk == HydrologyKind.WATERFALL.code() ? 1.85f : Math.min(2.1f, 1.35f + (float) Math.sqrt(q) * 0.06f));

                    // Cell center in local block space, with deterministic subtle meander offset <= 0.75 blocks
                    long h = mixHash(seed, nx + tileX * GRID_SIZE, nz + tileZ * GRID_SIZE);
                    float jitterX = (((h & 0xFF) / 255.0f) - 0.5f) * 1.2f;
                    float jitterZ = ((((h >>> 8) & 0xFF) / 255.0f) - 0.5f) * 1.2f;
                    float centerX = nx * CELL_STEP + 2.0f + jitterX;
                    float centerZ = nz * CELL_STEP + 2.0f + jitterZ;

                    // Distance to line segment along the cell's flow direction for continuous channel ribbons
                    float rx = (localX + 0.5f) - centerX;
                    float rz = (localZ + 0.5f) - centerZ;
                    float fx = flowX[nIdx];
                    float fz = flowZ[nIdx];
                    float proj = Math.max(-2.2f, Math.min(2.2f, rx * fx + rz * fz));
                    float px = rx - fx * proj;
                    float pz = rz - fz * proj;
                    float distSq = px * px + pz * pz;

                    if (distSq <= halfW * halfW && distSq < bestDistSq) {
                        bestDistSq = distSq;
                        bestIdx = nIdx;
                        bestHalfWidth = halfW;
                    }
                }
            }

            if (bestIdx < 0) {
                return HydrologySample.NONE;
            }

            return new HydrologySample(
                    HydrologyKind.fromCode(kind[bestIdx]),
                    waterY[bestIdx],
                    bedY[bestIdx],
                    flowDir[bestIdx],
                    flowX[bestIdx],
                    flowZ[bestIdx],
                    discharge[bestIdx],
                    cascade[bestIdx]);
        }

        /** Package-private diagnostic accessor for testing monotonic downhill flow across the tile DAG. */
        int gridWaterY(int cx, int cz) { return waterY[cz * GRID_SIZE + cx]; }
        byte gridKind(int cx, int cz) { return kind[cz * GRID_SIZE + cx]; }
        byte gridFlowDir(int cx, int cz) { return flowDir[cz * GRID_SIZE + cx]; }
        float gridDischarge(int cx, int cz) { return discharge[cz * GRID_SIZE + cx]; }
    }

    private static long mixHash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 30;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27;
        return h;
    }

    // ------------------------------------------------------------------ Zero-boxing primitive min-heap

    private static final class IntMinHeap {
        private final int[] indices;
        private final int[] keys;
        private int size;

        IntMinHeap(int capacity) {
            this.indices = new int[capacity];
            this.keys = new int[capacity];
        }

        boolean isEmpty() {
            return size == 0;
        }

        void push(int index, int key) {
            int i = size++;
            indices[i] = index;
            keys[i] = key;
            while (i > 0) {
                int parent = (i - 1) >>> 1;
                if (keys[parent] <= keys[i]) break;
                swap(i, parent);
                i = parent;
            }
        }

        int pop() {
            int root = indices[0];
            int last = --size;
            if (last > 0) {
                indices[0] = indices[last];
                keys[0] = keys[last];
                int i = 0;
                while (true) {
                    int left = (i << 1) + 1;
                    if (left >= last) break;
                    int right = left + 1;
                    int smallest = (right < last && keys[right] < keys[left]) ? right : left;
                    if (keys[i] <= keys[smallest]) break;
                    swap(i, smallest);
                    i = smallest;
                }
            }
            return root;
        }

        private void swap(int a, int b) {
            int ti = indices[a]; indices[a] = indices[b]; indices[b] = ti;
            int tk = keys[a]; keys[a] = keys[b]; keys[b] = tk;
        }
    }
}
