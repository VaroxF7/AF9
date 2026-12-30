package com.ashfall.lod.sync;

import com.ashfall.lod.api.TerrainColumnSampler;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Background analytical distant-terrain feeder consuming {@link TerrainColumnSampler}
 * (bridged to {@code ashfall-terrain}'s {@code ITerrainQueryApi}) to populate distant LOD sections
 * out to 512+ chunks asynchronously without invoking full Minecraft chunk generation.
 */
public final class AnalyticalTerrainFeeder implements AutoCloseable {

    private final TerrainColumnSampler sampler;
    private final ExecutorService executor;

    public AnalyticalTerrainFeeder(TerrainColumnSampler sampler, int workerThreads) {
        this.sampler = sampler;
        this.executor = Executors.newFixedThreadPool(
                Math.max(1, workerThreads),
                Thread.ofPlatform().name("ashfall-lod-feeder-", 0).daemon(true).factory()
        );
    }

    public CompletableFuture<VoxelSection> generateSectionAsync(
            LodOctree octree,
            String dimensionId,
            long worldSeed,
            long sectionKey
    ) {
        return CompletableFuture.supplyAsync(
                () -> generateSection(octree, dimensionId, worldSeed, sectionKey),
                executor
        );
    }

    /**
     * Synthesizes a 32x32x32 LOD {@link VoxelSection} at any octree level {@code L0..L4}
     * directly from analytical height/biome/hydrology samples.
     */
    public VoxelSection generateSection(
            LodOctree octree,
            String dimensionId,
            long worldSeed,
            long sectionKey
    ) {
        int lvl = SectionKey.level(sectionKey);
        int step = SectionKey.voxelSizeBlocks(lvl);
        int baseX = SectionKey.minBlockX(sectionKey);
        int baseY = SectionKey.minBlockY(sectionKey);
        int baseZ = SectionKey.minBlockZ(sectionKey);

        TerrainColumnSampler.ColumnSample[] grid = sampler.sampleGrid(
                dimensionId, worldSeed,
                baseX + (step >>> 1),
                baseZ + (step >>> 1),
                VoxelSection.SIZE,
                VoxelSection.SIZE,
                step
        );

        VoxelSection section = new VoxelSection(sectionKey);
        int maxSectionY = baseY + SectionKey.sectionSpanBlocks(lvl);

        for (int lz = 0; lz < VoxelSection.SIZE; lz++) {
            for (int lx = 0; lx < VoxelSection.SIZE; lx++) {
                TerrainColumnSampler.ColumnSample col = grid[lz * VoxelSection.SIZE + lx];
                if (col == null) {
                    continue;
                }
                int topY = Math.max(col.surfaceY(), col.hasWater() ? col.waterSurfaceY() : col.surfaceY());
                if (topY < baseY) {
                    continue; // Column entirely below this section
                }

                for (int ly = 0; ly < VoxelSection.SIZE; ly++) {
                    int wy = baseY + ly * step;
                    if (wy > topY) {
                        break;
                    }
                    long voxel;
                    if (wy <= col.surfaceY()) {
                        int depthBelowSurface = col.surfaceY() - wy;
                        int modelId;
                        if (depthBelowSurface < step) {
                            modelId = col.surfaceModelId();
                        } else if (depthBelowSurface < step * 4) {
                            modelId = col.subsurfaceModelId();
                        } else {
                            modelId = col.deepStoneModelId();
                        }
                        int sky = (wy + step > col.surfaceY() && !col.hasWater()) ? col.skyLight() : 0;
                        voxel = PackedVoxel.packOpaque(modelId, col.biomeId(), 0, sky);
                    } else if (col.hasWater() && wy <= col.waterSurfaceY()) {
                        boolean falling = col.isCascade();
                        int flow = col.isStreamOrLake() ? 1 : 0;
                        voxel = PackedVoxel.packFluid(
                                col.fluidModelId(), col.biomeId(), 0, col.skyLight(),
                                true, falling, flow
                        );
                    } else {
                        voxel = PackedVoxel.AIR;
                    }

                    if (!PackedVoxel.isAir(voxel)) {
                        section.set(lx, ly, lz, voxel);
                    }
                }
            }
        }

        if (baseY <= maxSectionY) {
            octree.putSection(section);
        }
        return section;
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
