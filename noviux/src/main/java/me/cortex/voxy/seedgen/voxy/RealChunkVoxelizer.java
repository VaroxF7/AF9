package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldConversionFactory;
import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.common.world.other.Mapper;
import me.cortex.voxy.seedgen.terrain.RealChunkLighting;
import me.cortex.voxy.seedgen.terrain.RealChunkPipeline;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Converts finalized real {@link ChunkAccess} chunks (produced by {@link RealChunkPipeline})
 * 1:1 into Voxy {@link VoxelizedSection}s with full block/sky lighting and inserts them
 * across all near-to-mid LOD levels ({@code 0..4}).
 */
final class RealChunkVoxelizer {
    private static final ThreadLocal<VoxelizedSection> TL_SECTION =
            ThreadLocal.withInitial(VoxelizedSection::createEmpty);

    private RealChunkVoxelizer() {}

    /**
     * Generates and voxelizes every non-skipped chunk in the {@code 8x8}-chunk tile {@code (tileX, tileZ)}.
     *
     * @return {@code true} if at least one chunk in the tile was newly written
     */
    static boolean writeTile(
            RealChunkPipeline pipeline,
            ServerLevel level,
            WorldEngine engine,
            FillStats stats,
            Runnable beforeWrite,
            int tileX,
            int tileZ,
            long skipMask) {
        int baseCx = tileX * SeedFill.TILE_CHUNKS;
        int baseCz = tileZ * SeedFill.TILE_CHUNKS;
        int minSection = level.getMinSection();
        int maxSectionExclusive = level.getMaxSection();
        boolean hasSkyLight = level.dimensionType().hasSkyLight();
        Mapper mapper = engine.getMapper();
        VoxelizedSection voxSection = TL_SECTION.get();
        RealChunkLighting.LightVolume[] volRef = new RealChunkLighting.LightVolume[1];

        boolean wroteAny = false;
        for (int lcz = 0; lcz < SeedFill.TILE_CHUNKS; lcz++) {
            for (int lcx = 0; lcx < SeedFill.TILE_CHUNKS; lcx++) {
                int bit = (lcz << 3) | lcx;
                if (((skipMask >>> bit) & 1L) != 0L) {
                    continue;
                }

                int cx = baseCx + lcx;
                int cz = baseCz + lcz;
                long tStart = System.nanoTime();

                try (RealChunkPipeline.PinnedGrid grid = pipeline.ensureChunkReady(cx, cz)) {
                    RealChunkLighting.SectionRange range = grid.computeRangeAndLight(
                            minSection,
                            maxSectionExclusive,
                            hasSkyLight,
                            volRef
                    );
                    RealChunkLighting.LightVolume lightVol = volRef[0];

                    beforeWrite.run();
                    long tWriteStart = System.nanoTime();

                    ChunkAccess chunk = grid.centerChunk();
                    int sectionsWritten = 0;
                    for (int sy = range.minSy(); sy <= range.maxSy(); sy++) {
                        int secIdx = chunk.getSectionIndexFromSectionY(sy);
                        if (secIdx < 0 || secIdx >= chunk.getSectionsCount()) {
                            continue;
                        }
                        LevelChunkSection sec = chunk.getSection(secIdx);
                        if (sec == null) {
                            continue;
                        }

                        voxSection.setPosition(cx, sy, cz).zero();
                        WorldConversionFactory.convert(
                                voxSection,
                                mapper,
                                sec.getStates(),
                                sec.getBiomes(),
                                lightVol.supplierForSection(sy)
                        );
                        WorldVoxilizedSectionMipper.mipSection(voxSection, mapper);
                        WorldUpdater.insertUpdate(engine, voxSection);
                        sectionsWritten++;
                    }

                    long tEnd = System.nanoTime();
                    wroteAny = true;
                    if (stats != null) {
                        stats.sectionsWritten.add(sectionsWritten);
                        stats.chunksWritten.increment();
                        stats.columns.add(256);
                        stats.fillNanos.add(tWriteStart - tStart);
                        stats.writeNanos.add(tEnd - tWriteStart);
                    }
                }
            }
        }

        return wroteAny;
    }
}
