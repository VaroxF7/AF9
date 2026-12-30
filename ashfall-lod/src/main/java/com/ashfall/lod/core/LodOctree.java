package com.ashfall.lod.core;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 5-level hierarchical voxel octree ({@code L0..L4}) with deterministic 2x2x2 mip downsampling.
 *
 * <p>Thread-safe across concurrent chunk ingestion, analytical terrain feeding, and meshing workers.
 */
public final class LodOctree {

    private final ConcurrentHashMap<Long, VoxelSection> sections = new ConcurrentHashMap<>();

    public VoxelSection getSection(long key) {
        return sections.get(key);
    }

    public VoxelSection getOrCreateSection(long key) {
        return sections.computeIfAbsent(key, VoxelSection::new);
    }

    public void putSection(VoxelSection section) {
        sections.put(section.key(), section);
    }

    public VoxelSection removeSection(long key) {
        return sections.remove(key);
    }

    public int sectionCount() {
        return sections.size();
    }

    public Collection<VoxelSection> allSections() {
        return Collections.unmodifiableCollection(sections.values());
    }

    /**
     * Sets a single block at world coordinates in L0 and propagates 2x2x2 mip updates up to L4.
     *
     * @return set of modified section keys across L0..L4.
     */
    public Set<Long> setBlockAndPropagate(int blockX, int blockY, int blockZ, long packedVoxel) {
        long l0Key = SectionKey.fromBlockPos(0, blockX, blockY, blockZ);
        VoxelSection l0 = getOrCreateSection(l0Key);
        int lx = blockX & SectionKey.SECTION_MASK;
        int ly = blockY & SectionKey.SECTION_MASK;
        int lz = blockZ & SectionKey.SECTION_MASK;

        if (!l0.set(lx, ly, lz, packedVoxel)) {
            return Set.of();
        }

        Set<Long> modified = new HashSet<>(SectionKey.NUM_LEVELS);
        modified.add(l0Key);
        propagateVoxelUp(l0Key, lx, ly, lz, modified);
        return modified;
    }

    /**
     * Propagates an entire child section upward through all ancestor levels {@code level+1 .. L4}.
     *
     * @return set of parent/ancestor keys whose voxels changed.
     */
    public Set<Long> propagateSectionUp(long childKey) {
        Set<Long> modified = new HashSet<>();
        long currKey = childKey;
        while (SectionKey.hasParent(currKey)) {
            VoxelSection child = sections.get(currKey);
            long parentKey = SectionKey.parent(currKey);
            VoxelSection parent = getOrCreateSection(parentKey);
            boolean changed = downsampleChildIntoParent(currKey, child, parent);
            if (!changed) {
                break;
            }
            modified.add(parentKey);
            currKey = parentKey;
        }
        return modified;
    }

    private void propagateVoxelUp(long childKey, int cx, int cy, int cz, Set<Long> modified) {
        long currKey = childKey;
        int lx = cx;
        int ly = cy;
        int lz = cz;

        while (SectionKey.hasParent(currKey)) {
            VoxelSection child = sections.get(currKey);
            if (child == null) {
                break;
            }
            long parentKey = SectionKey.parent(currKey);
            VoxelSection parent = getOrCreateSection(parentKey);

            int baseX = lx & ~1;
            int baseY = ly & ~1;
            int baseZ = lz & ~1;

            long reduced = reduce2x2x2(child, baseX, baseY, baseZ);

            int px = ((SectionKey.x(currKey) & 1) << 4) + (baseX >>> 1);
            int py = ((SectionKey.y(currKey) & 1) << 4) + (baseY >>> 1);
            int pz = ((SectionKey.z(currKey) & 1) << 4) + (baseZ >>> 1);

            if (!parent.set(px, py, pz, reduced)) {
                break;
            }
            modified.add(parentKey);

            currKey = parentKey;
            lx = px;
            ly = py;
            lz = pz;
        }
    }

    /**
     * Downsamples an entire 32x32x32 child section into its corresponding 16x16x16 octant inside
     * the parent section using deterministic 2x2x2 majority/priority reduction.
     */
    public static boolean downsampleChildIntoParent(long childKey, VoxelSection child, VoxelSection parent) {
        int octOffsetX = (SectionKey.x(childKey) & 1) << 4;
        int octOffsetY = (SectionKey.y(childKey) & 1) << 4;
        int octOffsetZ = (SectionKey.z(childKey) & 1) << 4;

        boolean anyChanged = false;
        for (int py = 0; py < 16; py++) {
            int cy = py << 1;
            for (int pz = 0; pz < 16; pz++) {
                int cz = pz << 1;
                for (int px = 0; px < 16; px++) {
                    int cx = px << 1;
                    long reduced = child == null ? PackedVoxel.AIR : reduce2x2x2(child, cx, cy, cz);
                    if (parent.set(octOffsetX + px, octOffsetY + py, octOffsetZ + pz, reduced)) {
                        anyChanged = true;
                    }
                }
            }
        }
        return anyChanged;
    }

    /**
     * Deterministic 2x2x2 voxel mip filter:
     * <ul>
     *   <li>Ignores air unless all 8 samples are air.</li>
     *   <li>Scores solid/opaque blocks highest, then cutout/leaves, then fluids, with tie-breaking
     *       by upper-Y bias (surface preservation) and deterministic lowest modelId.</li>
     *   <li>Preserves max skyLight and max blockLight across non-air samples (or air neighbors for skyLight)
     *       so mip levels don't turn artificially dark.</li>
     * </ul>
     */
    public static long reduce2x2x2(VoxelSection child, int bx, int by, int bz) {
        long[] samples = new long[8];
        int nonAirCount = 0;
        int maxSky = 0;
        int maxBlock = 0;

        int sIdx = 0;
        for (int dy = 0; dy < 2; dy++) {
            for (int dz = 0; dz < 2; dz++) {
                for (int dx = 0; dx < 2; dx++) {
                    long v = child.get(bx + dx, by + dy, bz + dz);
                    samples[sIdx++] = v;
                    if (!PackedVoxel.isAir(v)) {
                        nonAirCount++;
                        maxSky = Math.max(maxSky, PackedVoxel.skyLight(v));
                        maxBlock = Math.max(maxBlock, PackedVoxel.blockLight(v));
                    }
                }
            }
        }

        if (nonAirCount == 0) {
            return PackedVoxel.AIR;
        }

        // Weighted majority voting over the 8 samples (at most 8 distinct entries -> O(64) tiny loop)
        long bestVoxel = PackedVoxel.AIR;
        int bestScore = Integer.MIN_VALUE;

        for (int i = 0; i < 8; i++) {
            long candidate = samples[i];
            if (PackedVoxel.isAir(candidate)) {
                continue;
            }
            int candModel = PackedVoxel.modelId(candidate);
            int count = 0;
            int upperBonus = 0;
            for (int j = 0; j < 8; j++) {
                if (!PackedVoxel.isAir(samples[j]) && PackedVoxel.modelId(samples[j]) == candModel) {
                    count++;
                    if (j >= 4) { // dy == 1 (upper half preserves terrain surface & water top)
                        upperBonus += 2;
                    }
                }
            }

            int materialPriority;
            if (PackedVoxel.isOpaque(candidate)) {
                materialPriority = 12;
            } else if (PackedVoxel.isCutout(candidate)) {
                materialPriority = 8;
            } else if (PackedVoxel.isFluid(candidate)) {
                materialPriority = 6;
            } else {
                materialPriority = 4;
            }

            int score = (count * 16) + materialPriority + upperBonus;
            if (score > bestScore || (score == bestScore && candModel < PackedVoxel.modelId(bestVoxel))) {
                bestScore = score;
                bestVoxel = candidate;
            }
        }

        return PackedVoxel.withLight(bestVoxel, maxBlock, maxSky);
    }

    /**
     * Fetches a neighbor voxel relative to a section, seamlessly crossing section boundaries
     * within the same LOD level.
     */
    public long getNeighborVoxel(long sectionKey, int x, int y, int z) {
        if ((x | y | z) >= 0 && x < VoxelSection.SIZE && y < VoxelSection.SIZE && z < VoxelSection.SIZE) {
            VoxelSection s = sections.get(sectionKey);
            return s == null ? PackedVoxel.AIR : s.get(x, y, z);
        }
        int dx = Math.floorDiv(x, VoxelSection.SIZE);
        int dy = Math.floorDiv(y, VoxelSection.SIZE);
        int dz = Math.floorDiv(z, VoxelSection.SIZE);
        long neighborKey = SectionKey.offset(sectionKey, dx, dy, dz);
        VoxelSection neighbor = sections.get(neighborKey);
        if (neighbor == null) {
            return PackedVoxel.AIR;
        }
        return neighbor.get(
                Math.floorMod(x, VoxelSection.SIZE),
                Math.floorMod(y, VoxelSection.SIZE),
                Math.floorMod(z, VoxelSection.SIZE)
        );
    }
}
