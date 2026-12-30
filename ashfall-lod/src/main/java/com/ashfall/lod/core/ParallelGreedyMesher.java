package com.ashfall.lod.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Clean-room parallel greedy/culled voxel mesher producing compact 8-byte quads grouped into
 * 16- or 32-quad Morton-ordered {@link Meshlet}s.
 *
 * <p>Key features:
 * <ul>
 *   <li>6-direction neighbor face culling across section boundaries.</li>
 *   <li><strong>Fluid side-face preservation</strong>: falling/flowing fluid columns preserve
 *       side faces against air or lower fluid levels so waterfalls &amp; rivers stay visually solid.</li>
 *   <li>2D greedy rectangle merging per slice (identical model, light, biome tint, render layer).</li>
 *   <li>Morton Z-order sorting and spatial meshlet packing with tight world-space AABBs and normal cones.</li>
 * </ul>
 */
public final class ParallelGreedyMesher implements AutoCloseable {

    private static final int SIZE = VoxelSection.SIZE; // 32

    private static final int[][] FACE_NORMALS = {
            { 0,  1,  0}, // 0: +Y
            { 0, -1,  0}, // 1: -Y
            { 0,  0,  1}, // 2: +Z
            { 0,  0, -1}, // 3: -Z
            { 1,  0,  0}, // 4: +X
            {-1,  0,  0}  // 5: -X
    };

    private final int maxQuadsPerMeshlet;
    private final boolean preserveFluidSideFaces;
    private final ExecutorService executor;

    public ParallelGreedyMesher(int workerThreads, int maxQuadsPerMeshlet, boolean preserveFluidSideFaces) {
        if (maxQuadsPerMeshlet != 16 && maxQuadsPerMeshlet != 32) {
            throw new IllegalArgumentException("maxQuadsPerMeshlet must be 16 or 32");
        }
        this.maxQuadsPerMeshlet = maxQuadsPerMeshlet;
        this.preserveFluidSideFaces = preserveFluidSideFaces;
        this.executor = Executors.newFixedThreadPool(
                Math.max(1, workerThreads),
                Thread.ofPlatform().name("ashfall-lod-mesher-", 0).daemon(true).factory()
        );
    }

    public CompletableFuture<MeshResult> meshAsync(LodOctree octree, long sectionKey) {
        return CompletableFuture.supplyAsync(() -> meshSection(octree, sectionKey), executor);
    }

    /**
     * Meshes a single 32x32x32 section synchronously using neighbor lookups from {@code octree}.
     */
    public MeshResult meshSection(LodOctree octree, long sectionKey) {
        VoxelSection section = octree.getSection(sectionKey);
        if (section == null || section.isEmpty()) {
            return new MeshResult(sectionKey, 0L, List.of(), 0);
        }

        // Partition quads by render layer (0..3) so each meshlet has uniform pipeline state
        @SuppressWarnings("unchecked")
        List<Long>[] layerQuads = new List[] {
                new ArrayList<Long>(),
                new ArrayList<Long>(),
                new ArrayList<Long>(),
                new ArrayList<Long>()
        };

        // Scratch 32x32 mask for greedy merging on each slice: stores merge-key or 0 if empty
        long[] mask = new long[SIZE * SIZE];

        for (int face = 0; face < 6; face++) {
            int nx = FACE_NORMALS[face][0];
            int ny = FACE_NORMALS[face][1];
            int nz = FACE_NORMALS[face][2];
            int faceBit = 1 << face;
            boolean isHorizontalSide = face >= 2;

            for (int slice = 0; slice < SIZE; slice++) {
                Arrays.fill(mask, 0L);
                boolean sliceHasAny = false;

                for (int v = 0; v < SIZE; v++) {
                    for (int u = 0; u < SIZE; u++) {
                        int x = coordX(face, slice, u, v);
                        int y = coordY(face, slice, u, v);
                        int z = coordZ(face, slice, u, v);

                        long voxel = section.get(x, y, z);
                        if (PackedVoxel.isAir(voxel)) {
                            continue;
                        }
                        if ((PackedVoxel.faceMask(voxel) & faceBit) == 0) {
                            continue;
                        }

                        long neighbor = octree.getNeighborVoxel(sectionKey, x + nx, y + ny, z + nz);
                        if (!shouldEmitFace(voxel, neighbor, isHorizontalSide)) {
                            continue;
                        }

                        // Pack merge-identity into 64-bit mask entry (everything except x,y,z,w,h)
                        long mergeKey = encodeMergeKey(voxel);
                        mask[v * SIZE + u] = mergeKey;
                        sliceHasAny = true;
                    }
                }

                if (!sliceHasAny) {
                    continue;
                }

                // Greedy 2D rectangle extraction over the 32x32 mask
                for (int v = 0; v < SIZE; v++) {
                    for (int u = 0; u < SIZE; ) {
                        long key = mask[v * SIZE + u];
                        if (key == 0L) {
                            u++;
                            continue;
                        }

                        // Expand width along U
                        int w = 1;
                        while (u + w < SIZE && mask[v * SIZE + u + w] == key) {
                            w++;
                        }

                        // Expand height along V
                        int h = 1;
                        outer:
                        while (v + h < SIZE) {
                            int rowOffset = (v + h) * SIZE + u;
                            for (int k = 0; k < w; k++) {
                                if (mask[rowOffset + k] != key) {
                                    break outer;
                                }
                            }
                            h++;
                        }

                        // Clear consumed cells
                        for (int dv = 0; dv < h; dv++) {
                            int rowOffset = (v + dv) * SIZE + u;
                            for (int du = 0; du < w; du++) {
                                mask[rowOffset + du] = 0L;
                            }
                        }

                        int ox = coordX(face, slice, u, v);
                        int oy = coordY(face, slice, u, v);
                        int oz = coordZ(face, slice, u, v);

                        int modelId = (int) (key & 0xFFFFL);
                        int blockLight = (int) ((key >>> 16) & 0xFL);
                        int skyLight = (int) ((key >>> 20) & 0xFL);
                        int biomeTint = (int) ((key >>> 24) & 0x3FFL);
                        int layer = (int) ((key >>> 34) & 0x3L);

                        long packedQuad = PackedQuad.pack(
                                ox, oy, oz, face, w, h,
                                modelId, blockLight, skyLight, biomeTint, layer
                        );
                        layerQuads[layer].add(packedQuad);
                        u += w;
                    }
                }
            }
        }

        // Morton-order and pack into 16/32-quad meshlets per render layer
        List<Meshlet> meshlets = new ArrayList<>();
        int totalQuads = 0;
        for (int layer = 0; layer < 4; layer++) {
            List<Long> qList = layerQuads[layer];
            if (qList.isEmpty()) {
                continue;
            }
            totalQuads += qList.size();
            packIntoMeshlets(sectionKey, layer, qList, meshlets);
        }

        section.clearMeshDirty();
        return new MeshResult(sectionKey, section.contentHash(), List.copyOf(meshlets), totalQuads);
    }

    private boolean shouldEmitFace(long voxel, long neighbor, boolean isHorizontalSide) {
        if (PackedVoxel.isAir(neighbor)) {
            return true;
        }
        // Opaque neighbor always hides the face unless current voxel is translucent and neighbor isn't opaque
        if (PackedVoxel.isOpaque(neighbor)) {
            return false;
        }
        // Fluid-specific culling & side-face preservation
        if (PackedVoxel.isFluid(voxel)) {
            if (PackedVoxel.isFluid(neighbor)) {
                if (preserveFluidSideFaces && isHorizontalSide) {
                    // Preserve side face on falling waterfalls or flow level drops (e.g. terraced streams)
                    if (PackedVoxel.isFallingFluid(voxel) && !PackedVoxel.isFallingFluid(neighbor)) {
                        return true;
                    }
                    if (PackedVoxel.fluidFlowLevel(voxel) < PackedVoxel.fluidFlowLevel(neighbor)) {
                        return true;
                    }
                }
                // Same fluid type at same/higher level -> cull interior face
                return PackedVoxel.modelId(voxel) != PackedVoxel.modelId(neighbor);
            }
            // Fluid adjacent to cutout/translucent non-fluid block -> preserve face
            return true;
        }
        // Solid or cutout block adjacent to non-opaque (fluid, glass, leaves) -> emit face
        if (PackedVoxel.isCutout(voxel) && PackedVoxel.isCutout(neighbor)) {
            // Keep cutout foliage faces so leaves don't become hollow shells
            return true;
        }
        return true;
    }

    private static long encodeMergeKey(long voxel) {
        long modelId = PackedVoxel.modelId(voxel) & 0xFFFFL;
        long blockLight = PackedVoxel.blockLight(voxel) & 0xFL;
        long skyLight = PackedVoxel.skyLight(voxel) & 0xFL;
        long biomeTint = PackedVoxel.biomeId(voxel) & 0x3FFL;
        long layer = PackedVoxel.renderLayer(voxel) & 0x3L;
        long fluidFlags = PackedVoxel.fluidFlags(voxel) & 0xFFL;
        // Bit 63 set so mergeKey is always non-zero
        return (1L << 63)
                | modelId
                | (blockLight << 16)
                | (skyLight << 20)
                | (biomeTint << 24)
                | (layer << 34)
                | (fluidFlags << 36);
    }

    private void packIntoMeshlets(long sectionKey, int layer, List<Long> quads, List<Meshlet> out) {
        // Sort by (Morton3D(x,y,z), face) for tight spatial bounding boxes & normal cones
        quads.sort((a, b) -> {
            int ma = PackedQuad.mortonKey(a);
            int mb = PackedQuad.mortonKey(b);
            int cmp = Integer.compare(ma, mb);
            return cmp != 0 ? cmp : Integer.compare(PackedQuad.face(a), PackedQuad.face(b));
        });

        int baseWorldX = SectionKey.minBlockX(sectionKey);
        int baseWorldY = SectionKey.minBlockY(sectionKey);
        int baseWorldZ = SectionKey.minBlockZ(sectionKey);
        float voxelScale = SectionKey.voxelSizeBlocks(SectionKey.level(sectionKey));

        int total = quads.size();
        for (int start = 0; start < total; start += maxQuadsPerMeshlet) {
            int end = Math.min(total, start + maxQuadsPerMeshlet);
            int count = end - start;
            long[] chunk = new long[count];

            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
            float sumNx = 0f, sumNy = 0f, sumNz = 0f;
            int faceMask = 0;

            for (int i = 0; i < count; i++) {
                long q = quads.get(start + i);
                chunk[i] = q;

                int face = PackedQuad.face(q);
                faceMask |= (1 << face);
                sumNx += FACE_NORMALS[face][0];
                sumNy += FACE_NORMALS[face][1];
                sumNz += FACE_NORMALS[face][2];

                int qx = PackedQuad.x(q);
                int qy = PackedQuad.y(q);
                int qz = PackedQuad.z(q);
                int w = PackedQuad.width(q);
                int h = PackedQuad.height(q);

                // Compute local AABB extents of this quad
                int lx0 = qx, ly0 = qy, lz0 = qz;
                int lx1 = qx, ly1 = qy, lz1 = qz;
                switch (face) {
                    case PackedQuad.FACE_UP -> { ly0 = qy + 1; ly1 = qy + 1; lx1 = qx + w; lz1 = qz + h; }
                    case PackedQuad.FACE_DOWN -> { lx1 = qx + w; lz1 = qz + h; }
                    case PackedQuad.FACE_SOUTH -> { lz0 = qz + 1; lz1 = qz + 1; lx1 = qx + w; ly1 = qy + h; }
                    case PackedQuad.FACE_NORTH -> { lx1 = qx + w; ly1 = qy + h; }
                    case PackedQuad.FACE_EAST -> { lx0 = qx + 1; lx1 = qx + 1; lz1 = qz + w; ly1 = qy + h; }
                    case PackedQuad.FACE_WEST -> { lz1 = qz + w; ly1 = qy + h; }
                    default -> {}
                }

                minX = Math.min(minX, baseWorldX + lx0 * voxelScale);
                minY = Math.min(minY, baseWorldY + ly0 * voxelScale);
                minZ = Math.min(minZ, baseWorldZ + lz0 * voxelScale);
                maxX = Math.max(maxX, baseWorldX + lx1 * voxelScale);
                maxY = Math.max(maxY, baseWorldY + ly1 * voxelScale);
                maxZ = Math.max(maxZ, baseWorldZ + lz1 * voxelScale);
            }

            // Compute backface normal cone (if all normals point within a hemisphere)
            float len = (float) Math.sqrt(sumNx * sumNx + sumNy * sumNy + sumNz * sumNz);
            float axisX = 0f, axisY = 1f, axisZ = 0f, cosCutoff = -1.0f;
            if (len > 1e-4f) {
                axisX = sumNx / len;
                axisY = sumNy / len;
                axisZ = sumNz / len;
                float minDot = 1.0f;
                for (int f = 0; f < 6; f++) {
                    if ((faceMask & (1 << f)) != 0) {
                        float dot = axisX * FACE_NORMALS[f][0] + axisY * FACE_NORMALS[f][1] + axisZ * FACE_NORMALS[f][2];
                        minDot = Math.min(minDot, dot);
                    }
                }
                // Backface cone cull threshold: sin(halfAngle) = sqrt(1 - minDot^2)
                cosCutoff = minDot > 0.0f ? (float) Math.sqrt(Math.max(0.0f, 1.0f - minDot * minDot)) : -1.0f;
            }

            out.add(new Meshlet(
                    sectionKey, layer, faceMask,
                    minX, minY, minZ, maxX, maxY, maxZ,
                    axisX, axisY, axisZ, cosCutoff,
                    chunk
            ));
        }
    }

    // Face-aligned (slice, u, v) -> local (x, y, z) coordinate mapping
    // Matches PackedQuad & common_lod.glsl UV orientation:
    //   +Y / -Y : slice=Y, u=X, v=Z
    //   +Z / -Z : slice=Z, u=X, v=Y
    //   +X / -X : slice=X, u=Z, v=Y
    private static int coordX(int face, int slice, int u, int v) {
        return switch (face) {
            case PackedQuad.FACE_UP, PackedQuad.FACE_DOWN, PackedQuad.FACE_SOUTH, PackedQuad.FACE_NORTH -> u;
            case PackedQuad.FACE_EAST, PackedQuad.FACE_WEST -> slice;
            default -> 0;
        };
    }

    private static int coordY(int face, int slice, int u, int v) {
        return switch (face) {
            case PackedQuad.FACE_UP, PackedQuad.FACE_DOWN -> slice;
            case PackedQuad.FACE_SOUTH, PackedQuad.FACE_NORTH, PackedQuad.FACE_EAST, PackedQuad.FACE_WEST -> v;
            default -> 0;
        };
    }

    private static int coordZ(int face, int slice, int u, int v) {
        return switch (face) {
            case PackedQuad.FACE_UP, PackedQuad.FACE_DOWN -> v;
            case PackedQuad.FACE_SOUTH, PackedQuad.FACE_NORTH -> slice;
            case PackedQuad.FACE_EAST, PackedQuad.FACE_WEST -> u;
            default -> 0;
        };
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    public record MeshResult(long sectionKey, long sectionHash, List<Meshlet> meshlets, int totalQuads) {}
}
