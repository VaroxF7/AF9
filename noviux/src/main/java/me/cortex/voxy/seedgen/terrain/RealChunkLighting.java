package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.common.voxelization.ILightingSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * Computes self-contained block light and sky light for a chunk and its surrounding margin
 * from finalized (post-FEATURES) {@link ChunkAccess} block states.
 *
 * <p>Emits Voxy-compatible packed light bytes: high nibble = block light (0..15),
 * low nibble = sky light (0..15). All arrays are thread-local and reused across chunks
 * to minimize GC pressure during multi-threaded SeedGen runs.</p>
 */
public final class RealChunkLighting {
    public static final int PAD = 8;
    public static final int SIZE_XZ = 16 + 2 * PAD; // 32
    private static final int Z_SHIFT = 5;
    private static final int Y_SHIFT = 10;
    private static final int SLICE_AREA = SIZE_XZ * SIZE_XZ; // 1024

    private static final ThreadLocal<LightVolume> TL_VOLUME = ThreadLocal.withInitial(LightVolume::new);

    private RealChunkLighting() {}

    /**
     *Inclusive world section Y range {@code [minSy, maxSy]} needed when voxelizing the center chunk
     * so adjacent lower/air sections provide accurate sky light for {@link me.cortex.voxy.client.core.rendering.building.RenderDataFactory}.
     */
    public record SectionRange(int minSy, int maxSy, boolean hasAnyBlocks) {}

    /**
     * Computes the inclusive section Y range to voxelize for the center chunk (index 4 in {@code grid3x3},
     * laid out row-major as {@code (dz + 1) * 3 + (dx + 1)}). Aligned to {@code 32^3} L0 section pairs
     * via {@code & ~1} / {@code | 1} and expanded by 1 section above/below non-air geometry across the 3x3
     * so opaque section boundary faces always have populated air light neighbors.
     */
    public static SectionRange computeSectionRange(ChunkAccess[] grid3x3, int minSection, int maxSectionExclusive) {
        int maxValidSy = maxSectionExclusive - 1;
        int minFilled = Integer.MAX_VALUE;
        int maxFilled = Integer.MIN_VALUE;

        for (ChunkAccess chunk : grid3x3) {
            if (chunk == null) continue;
            LevelChunkSection[] sections = chunk.getSections();
            for (int idx = 0; idx < sections.length; idx++) {
                LevelChunkSection sec = sections[idx];
                if (sec != null && !sec.hasOnlyAir()) {
                    int sy = chunk.getSectionYFromSectionIndex(idx);
                    if (sy < minFilled) minFilled = sy;
                    if (sy > maxFilled) maxFilled = sy;
                }
            }
        }

        if (maxFilled < minFilled) {
            int sy0 = minSection;
            int sy1 = Math.min(maxValidSy, sy0 | 1);
            return new SectionRange(sy0, sy1, false);
        }

        int minSy = Math.max(minSection, (Math.max(minSection, minFilled - 1)) & ~1);
        int maxSy = Math.min(maxValidSy, (Math.min(maxValidSy, maxFilled + 1)) | 1);
        return new SectionRange(minSy, maxSy, true);
    }

    /**
     * Computes light for the center chunk ({@code grid3x3[4]}) over {@code range} using the thread-local
     * {@link LightVolume}. The returned {@link LightVolume} is valid on the calling thread until the next
     * call to {@link #computeForGrid}.
     */
    public static LightVolume computeForGrid(ChunkAccess[] grid3x3, SectionRange range, boolean hasSkyLight) {
        LightVolume vol = extractGrid(grid3x3, range);
        vol.compute(hasSkyLight);
        return vol;
    }

    /**
     * Copies opacity/emission of the 3x3 grid into the thread-local volume (the only step that reads chunks, so
     * the only one that needs the neighbour lock). Follow with {@link LightVolume#compute(boolean)} outside it.
     */
    public static LightVolume extractGrid(ChunkAccess[] grid3x3, SectionRange range) {
        LightVolume vol = TL_VOLUME.get();
        vol.reset(range.minSy(), range.maxSy());

        if (range.hasAnyBlocks()) {
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    ChunkAccess chunk = grid3x3[(dz + 1) * 3 + (dx + 1)];
                    if (chunk == null) continue;

                    int wx0 = dx < 0 ? 16 - PAD : 0;
                    int wx1 = dx > 0 ? PAD : 16;
                    int wz0 = dz < 0 ? 16 - PAD : 0;
                    int wz1 = dz > 0 ? PAD : 16;

                    int pxOrigin = (dx * 16) + PAD;
                    int pzOrigin = (dz * 16) + PAD;
                    extractChunkBox(vol, chunk, wx0, wx1, wz0, wz1, pxOrigin, pzOrigin, range.minSy(), range.maxSy(), mpos);
                }
            }
        }

        return vol;
    }

    private static void extractChunkBox(
            LightVolume vol,
            ChunkAccess chunk,
            int wx0, int wx1,
            int wz0, int wz1,
            int pxOrigin, int pzOrigin,
            int minSy, int maxSy,
            BlockPos.MutableBlockPos mpos) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int minY = minSy << 4;

        for (int sy = minSy; sy <= maxSy; sy++) {
            int secIdx = chunk.getSectionIndexFromSectionY(sy);
            if (secIdx < 0 || secIdx >= chunk.getSectionsCount()) continue;
            LevelChunkSection section = chunk.getSection(secIdx);
            if (section == null || section.hasOnlyAir()) continue;

            int wyBase = sy << 4;
            int pyBase = wyBase - minY;
            for (int ly = 0; ly < 16; ly++) {
                int wy = wyBase + ly;
                int py = pyBase + ly;
                int yOff = py << Y_SHIFT;
                for (int lz = wz0; lz < wz1; lz++) {
                    int wz = baseZ + lz;
                    int pz = pzOrigin + lz;
                    int yzOff = yOff | (pz << Z_SHIFT);
                    for (int lx = wx0; lx < wx1; lx++) {
                        BlockState state = section.getBlockState(lx, ly, lz);
                        if (state.isAir()) continue;

                        mpos.set(baseX + lx, wy, wz);
                        int opacity = LightVolume.clampNibble(state.getLightBlock(chunk, mpos));
                        int emission = LightVolume.clampNibble(state.getLightEmission(chunk, mpos));
                        if (opacity != 0 || emission != 0) {
                            vol.setVoxelRaw(yzOff | (pxOrigin + lx), opacity, emission);
                        }
                    }
                }
            }
        }
    }

    public static byte packLight(int blockLight, int skyLight) {
        return LightVolume.packLight(blockLight, skyLight);
    }

    /**
     * Reusable 32xHx32 light propagation volume. Center chunk (16xHx16) resides at
     * {@code px in [PAD, PAD + 15]}, {@code pz in [PAD, PAD + 15]}.
     */
    public static final class LightVolume {
        private int minSy;
        private int maxSy;
        private int ySize;
        private int volume;

        private byte[] opacity = new byte[0];
        private byte[] emission = new byte[0];
        private byte[] skyLight = new byte[0];
        private byte[] blockLight = new byte[0];

        private int[] emitters = new int[256];
        private int emitterCount;

        // Descending bucket queues for levels 2..15.
        private final int[][] buckets = new int[16][];
        private final int[] bucketSizes = new int[16];

        public LightVolume() {
            for (int lvl = 2; lvl <= 15; lvl++) {
                buckets[lvl] = new int[1024];
            }
        }

        public void reset(int minSy, int maxSy) {
            this.minSy = minSy;
            this.maxSy = maxSy;
            this.ySize = (maxSy - minSy + 1) * 16;
            this.volume = this.ySize * SLICE_AREA;
            if (this.opacity.length < this.volume) {
                this.opacity = new byte[this.volume];
                this.emission = new byte[this.volume];
                this.skyLight = new byte[this.volume];
                this.blockLight = new byte[this.volume];
            } else {
                Arrays.fill(this.opacity, 0, this.volume, (byte) 0);
                Arrays.fill(this.emission, 0, this.volume, (byte) 0);
                Arrays.fill(this.skyLight, 0, this.volume, (byte) 0);
                Arrays.fill(this.blockLight, 0, this.volume, (byte) 0);
            }
            this.emitterCount = 0;
        }

        /**
         * Sets voxel properties using chunk-local {@code lx, lz} in {@code [-PAD, 16 + PAD - 1]}
         * and {@code py} in {@code [0, ySize - 1]}. Intended primarily for tests.
         */
        public void setVoxel(int localX, int py, int localZ, int opacityVal, int emissionVal) {
            int px = localX + PAD;
            int pz = localZ + PAD;
            if (px < 0 || px >= SIZE_XZ || pz < 0 || pz >= SIZE_XZ || py < 0 || py >= ySize) {
                return;
            }
            setVoxelRaw((py << Y_SHIFT) | (pz << Z_SHIFT) | px, clampNibble(opacityVal), clampNibble(emissionVal));
        }

        public static byte packLight(int blockLight, int skyLight) {
            return (byte) (((blockLight & 0xF) << 4) | (skyLight & 0xF));
        }

        static int clampNibble(int v) {
            return v <= 0 ? 0 : Math.min(15, v);
        }

        void setVoxelRaw(int idx, int opacityVal, int emissionVal) {
            this.opacity[idx] = (byte) opacityVal;
            if (emissionVal > 0) {
                this.emission[idx] = (byte) emissionVal;
                addEmitter(idx);
            }
        }

        private void addEmitter(int idx) {
            if (emitterCount == emitters.length) {
                emitters = Arrays.copyOf(emitters, emitters.length * 2);
            }
            emitters[emitterCount++] = idx;
        }

        private void pushBucket(int lvl, int idx) {
            int sz = bucketSizes[lvl];
            int[] arr = buckets[lvl];
            if (sz == arr.length) {
                arr = Arrays.copyOf(arr, arr.length * 2);
                buckets[lvl] = arr;
            }
            arr[sz] = idx;
            bucketSizes[lvl] = sz + 1;
        }

        public void compute(boolean hasSkyLight) {
            if (hasSkyLight) {
                computeSkyLight();
            }
            if (emitterCount > 0) {
                computeBlockLight();
            }
        }

        private void computeSkyLight() {
            Arrays.fill(bucketSizes, 0);

            // Top-down direct column sky light pass.
            int topIdxBase = (ySize - 1) << Y_SHIFT;
            for (int pz = 0; pz < SIZE_XZ; pz++) {
                int zOff = pz << Z_SHIFT;
                for (int px = 0; px < SIZE_XZ; px++) {
                    int idx = topIdxBase | zOff | px;
                    int cur = 15;
                    for (int py = ySize - 1; py >= 0; py--, idx -= SLICE_AREA) {
                        int op = opacity[idx] & 0xF;
                        if (op >= 15) {
                            cur = 0;
                        } else if (op > 0 || cur < 15) {
                            cur = Math.max(0, cur - Math.max(1, op));
                        }
                        skyLight[idx] = (byte) cur;
                    }
                }
            }

            // Seed descending BFS buckets only for frontier cells that can increase a transparent neighbor.
            for (int idx = 0; idx < volume; idx++) {
                int s = skyLight[idx] & 0xFF;
                if (s < 2) continue;

                int x = idx & 31;
                int z = (idx >> Z_SHIFT) & 31;
                int y = idx >> Y_SHIFT;

                if (canImproveAnyNeighbor(skyLight, idx, s, x, y, z)) {
                    pushBucket(s, idx);
                }
            }

            propagateBuckets(skyLight);
        }

        private boolean canImproveAnyNeighbor(byte[] light, int idx, int s, int x, int y, int z) {
            if (x > 0 && canImprove(light, idx - 1, s)) return true;
            if (x < SIZE_XZ - 1 && canImprove(light, idx + 1, s)) return true;
            if (z > 0 && canImprove(light, idx - SIZE_XZ, s)) return true;
            if (z < SIZE_XZ - 1 && canImprove(light, idx + SIZE_XZ, s)) return true;
            if (y > 0 && canImprove(light, idx - SLICE_AREA, s)) return true;
            if (y < ySize - 1 && canImprove(light, idx + SLICE_AREA, s)) return true;
            return false;
        }

        private boolean canImprove(byte[] light, int nIdx, int srcLevel) {
            int op = opacity[nIdx] & 0xF;
            if (op >= 15) return false;
            int nl = srcLevel - Math.max(1, op);
            return nl > (light[nIdx] & 0xFF);
        }

        private void computeBlockLight() {
            Arrays.fill(bucketSizes, 0);
            for (int i = 0; i < emitterCount; i++) {
                int idx = emitters[i];
                int em = emission[idx] & 0xF;
                if (em > (blockLight[idx] & 0xFF)) {
                    blockLight[idx] = (byte) em;
                    if (em >= 2) {
                        pushBucket(em, idx);
                    }
                }
            }
            propagateBuckets(blockLight);
        }

        private void propagateBuckets(byte[] light) {
            for (int lvl = 15; lvl >= 2; lvl--) {
                int[] bucket = buckets[lvl];
                for (int i = 0; i < bucketSizes[lvl]; i++) {
                    int idx = bucket[i];
                    if ((light[idx] & 0xFF) != lvl) continue;

                    int x = idx & 31;
                    int z = (idx >> Z_SHIFT) & 31;
                    int y = idx >> Y_SHIFT;

                    if (x > 0) relaxNeighbor(light, idx - 1, lvl);
                    if (x < SIZE_XZ - 1) relaxNeighbor(light, idx + 1, lvl);
                    if (z > 0) relaxNeighbor(light, idx - SIZE_XZ, lvl);
                    if (z < SIZE_XZ - 1) relaxNeighbor(light, idx + SIZE_XZ, lvl);
                    if (y > 0) relaxNeighbor(light, idx - SLICE_AREA, lvl);
                    if (y < ySize - 1) relaxNeighbor(light, idx + SLICE_AREA, lvl);
                }
            }
        }

        private void relaxNeighbor(byte[] light, int nIdx, int srcLevel) {
            int op = opacity[nIdx] & 0xF;
            if (op >= 15) return;
            int nl = srcLevel - Math.max(1, op);
            if (nl > (light[nIdx] & 0xFF)) {
                light[nIdx] = (byte) nl;
                if (nl >= 2) {
                    pushBucket(nl, nIdx);
                }
            }
        }

        public int getSkyLight(int localX, int py, int localZ) {
            int idx = (py << Y_SHIFT) | ((localZ + PAD) << Z_SHIFT) | (localX + PAD);
            return skyLight[idx] & 0xFF;
        }

        public int getBlockLight(int localX, int py, int localZ) {
            int idx = (py << Y_SHIFT) | ((localZ + PAD) << Z_SHIFT) | (localX + PAD);
            return blockLight[idx] & 0xFF;
        }

        public byte getPacked(int localX, int py, int localZ) {
            int idx = (py << Y_SHIFT) | ((localZ + PAD) << Z_SHIFT) | (localX + PAD);
            return packLight(blockLight[idx], skyLight[idx]);
        }

        /**
         * Returns an {@link ILightingSupplier} expecting section-local coordinates {@code 0..15}
         * for world section {@code sy} within {@code [minSy, maxSy]}.
         */
        public ILightingSupplier supplierForSection(int sy) {
            int pyBase = (sy - minSy) << 4;
            return (lx, ly, lz) -> {
                int idx = ((pyBase + ly) << Y_SHIFT) | ((lz + PAD) << Z_SHIFT) | (lx + PAD);
                return packLight(blockLight[idx], skyLight[idx]);
            };
        }
    }
}
