package com.ashfall.terrain.hydrology;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import com.ashfall.terrain.AshfallBlocks;
import com.ashfall.terrain.api.HydrologyKind;
import com.ashfall.terrain.api.HydrologySample;
import com.ashfall.terrain.worldgen.AshfallColumns;

/**
 * Clean-room hydrology chunk carver that incises deterministic downhill streams,
 * highland rivers, alpine lakes, and cascading waterfalls from {@link WatershedGraph}
 * directly into chunk columns using lightweight {@link DirectionalWaterBlock}s.
 */
public final class HydrologyCarver {

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState COBBLESTONE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState CLAY = Blocks.CLAY.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();

    private HydrologyCarver() {}

    /**
     * Carves all downhill streams, alpine lakes, and waterfalls intersecting {@code chunk}.
     */
    public static void carveChunk(ChunkAccess chunk, long seed, int minY, int maxY, int seaLevel, HeightAt heightAt) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // Pre-fetch tile for the chunk's origin using the live chunk generator's exact heightfield
        WatershedGraph.WatershedTile tile = WatershedGraph.getOrBuildTile(
                seed,
                Math.floorDiv(minX, WatershedGraph.TILE_SIZE),
                Math.floorDiv(minZ, WatershedGraph.TILE_SIZE),
                seaLevel,
                heightAt::height);

        for (int lx = 0; lx < 16; lx++) {
            int wx = minX + lx;
            for (int lz = 0; lz < 16; lz++) {
                int wz = minZ + lz;
                HydrologySample sample = tile.sampleBlock(wx, wz);
                if (!sample.hasWater()) continue;

                int surfaceY = AshfallColumns.clampSurface(heightAt.height(wx, wz), minY, maxY);
                if (surfaceY <= seaLevel) continue;

                carveColumn(new ChunkColumnAdapter(chunk, lx, lz, pos), sample, surfaceY, minY, maxY, seaLevel);
            }
        }
    }

    /**
     * Carves a single column (shared between live chunk generation and analytical column builders).
     */
    public static void carveColumn(
            AshfallColumns.Column col,
            HydrologySample sample,
            int surfaceY,
            int minY,
            int maxY,
            int seaLevel) {
        if (!sample.hasWater() || surfaceY <= seaLevel) return;

        int waterTop;
        int bed;
        if (sample.kind() == HydrologyKind.ALPINE_LAKE) {
            // Alpine lakes fill enclosed terrain bowls directly resting on surfaceY; never float in mid-air
            if (sample.waterSurfaceY() > surfaceY + 5 || sample.waterSurfaceY() <= surfaceY) {
                return;
            }
            waterTop = Math.min(maxY - 2, Math.max(seaLevel + 1, sample.waterSurfaceY()));
            bed = Math.max(minY + 6, Math.min(surfaceY, Math.min(waterTop - 1, sample.bedY())));
        } else {
            // Streams, rivers, and waterfalls MUST be incised into solid terrain (never elevated above surfaceY!)
            if (sample.waterSurfaceY() > surfaceY + 3) {
                return;
            }
            int depth = sample.kind() == HydrologyKind.RIVER ? 2 : 1;
            waterTop = Math.min(maxY - 2, Math.min(surfaceY, Math.max(seaLevel, sample.waterSurfaceY())));
            if (waterTop <= seaLevel) {
                return;
            }
            int desiredBed = Math.min(waterTop - depth, sample.bedY());
            bed = Math.max(minY + 6, Math.min(surfaceY - 1, desiredBed));
            if (bed >= waterTop) {
                bed = waterTop - 1;
            }
        }

        // 1. Seal channel bed against underlying caves so streams never drain into voids
        BlockState bedMat = switch (sample.kind()) {
            case WATERFALL -> COBBLESTONE;
            case ALPINE_LAKE -> CLAY;
            case RIVER -> GRAVEL;
            case STREAM -> GRAVEL;
            default -> STONE;
        };
        if (!col.get(bed).is(Blocks.BEDROCK)) {
            col.set(bed, bedMat);
        }
        int sealY = bed - 1;
        if (sealY > minY + 4 && col.get(sealY).isAir()) {
            col.set(sealY, sealY < 0 ? DEEPSLATE : STONE);
        }

        // 2. Fill water column: still water for alpine lakes, DirectionalWaterBlock for moving streams/waterfalls
        BlockState waterBlock = sample.kind() == HydrologyKind.ALPINE_LAKE
                ? WATER
                : AshfallBlocks.directionalWater(
                        sample.flowDirIndex() >= 0 ? sample.flowDirIndex() : 0,
                        sample.cascade(),
                        sample.kind() == HydrologyKind.STREAM ? 7 : 8);

        for (int y = bed + 1; y <= waterTop; y++) {
            if (!col.get(y).is(Blocks.BEDROCK)) {
                col.set(y, waterBlock);
            }
        }

        // 3. Clear carved headroom above the stream/lake surface up through incised hill shoulders
        int clearTop = Math.min(maxY - 1, Math.max(surfaceY + 2, waterTop + 3));
        for (int y = waterTop + 1; y <= clearTop; y++) {
            BlockState existing = col.get(y);
            if (!existing.isAir() && !existing.is(Blocks.BEDROCK)) {
                col.set(y, AIR);
            }
        }
    }

    @FunctionalInterface
    public interface HeightAt {
        int height(int wx, int wz);
    }

    private static final class ChunkColumnAdapter implements AshfallColumns.Column {
        private final ChunkAccess chunk;
        private final int lx;
        private final int lz;
        private final BlockPos.MutableBlockPos pos;

        ChunkColumnAdapter(ChunkAccess chunk, int lx, int lz, BlockPos.MutableBlockPos pos) {
            this.chunk = chunk;
            this.lx = lx;
            this.lz = lz;
            this.pos = pos;
        }

        @Override
        public BlockState get(int y) {
            pos.set(lx, y, lz);
            return chunk.getBlockState(pos);
        }

        @Override
        public void set(int y, BlockState state) {
            pos.set(lx, y, lz);
            chunk.setBlockState(pos, state, 0);
        }
    }
}
