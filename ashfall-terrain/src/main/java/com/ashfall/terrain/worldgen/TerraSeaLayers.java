package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.block.PlantedLayerBlock;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Smooths the steps of the sea floor into ramps: layers of sand or gravel on every column of loose ground, as thick as the part of a block by which the ground
 * really lies higher than the block it was rounded to. So a step of a whole block becomes seven small ones, as the smooth snow and sand do on land
 * ({@link TerraColumns}). The layers hold water.
 *
 * <p>The last pass of {@link TerraSeaLife}: it knows by then what stands on the floor. Grass and kelp grow out of the layers ({@link PlantedLayerBlock}). Under
 * anything else, and on ground that has no layers, a column gets a whole block of ground where at least half of one is due, else none. Columns under corals stay as
 * they are, and so do bare rock and the mounds of the reefs. It reads and changes only its own chunk, and the height follows from the seed alone, so the
 * order of the chunks does not matter and far terrain shows the same.
 */
final class TerraSeaLayers {

    private TerraSeaLayers() {}

    static void smooth(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, TerraReef.Plan reef, int seaLevel) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            int x = chunk.getMinBlockX() + (i & 15), z = chunk.getMinBlockZ() + (i >> 4), ground = biomes.heightAt(x, z, seaLevel);
            if (ground >= seaLevel || reef != null && reef.covers(x, z)) continue;
            BlockState bed = level.getBlockState(pos.set(x, ground, z));
            if (!loose(bed) || !sea(biomes, x, z)) continue;
            int eighths = eighths(biomes, x, z, ground, seaLevel);
            if (eighths > 0) raise(level, pos.set(x, ground + 1, z), bed, eighths, seaLevel);
        }
    }

    /** The oceans and the water in front of their beaches; ponds and rivers have beds of their own. */
    private static boolean sea(TerraBiomeSource biomes, int x, int z) {
        String id = TerraColumns.biomeId(biomes.getBiomeAtBlock(x, z));
        return id.contains("ocean") || id.contains("beach") || id.equals("ashfall_terrain:arctic_serene");
    }

    /** How many eighths of a block the ground of a column lies over the lower edge of what was rounded to its block, 0 to 8. Pure. */
    static int eighths(TerraBiomeSource biomes, int x, int z, int ground, int seaLevel) {
        float part = biomes.heightFAt(x, z, seaLevel) - ground + 0.5f;
        if (part <= 0.0f || part > 1.01f) return 0; // not this column's own ground
        NoiseGenerator noise = biomes.getTerrainNoise();
        int kind = TerraSeabed.kind((float) biomes.climateAt(x, z)[0]);
        if (kind <= TerraSeabed.LUKEWARM) part *= 1.0f - TerraTerrain.smooth(0.08f, 0.20f, TerraOcean.reefRock(noise, kind, x, z));
        return Math.round(part * 8.0f);
    }

    /** Loose ground, against rock. */
    private static boolean loose(BlockState bed) {
        return bed.is(Blocks.SAND) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.RED_SAND) || heavy(bed);
    }

    /** Ground there are no layers of: it is raised by a whole block or not at all. */
    private static boolean heavy(BlockState bed) {
        return bed.is(Blocks.CLAY) || bed.is(Blocks.MUD) || bed == TerraSeabed.rubble() || bed == TerraSeabed.silt() || bed == TerraArcticGround.till();
    }

    private static void raise(WorldGenLevel level, BlockPos.MutableBlockPos pos, BlockState bed, int eighths, int seaLevel) {
        BlockState there = level.getBlockState(pos);
        if (there.is(Blocks.WATER) && there.getFluidState().isSource()) {
            if (pos.getY() >= seaLevel) eighths = Math.min(eighths, 6); // the ground does not break through the surface
            BlockState layer = eighths == 8 ? null : TerraBlocks.layerUnderWater(bed, eighths);
            if (layer != null) level.setBlock(pos, layer, 2);
            else if (eighths >= 4 && pos.getY() < seaLevel) level.setBlock(pos, bed, 2);
            return;
        }
        if (pos.getY() + 2 > seaLevel) return;
        BlockPos at = pos.immutable(), up = at.above();
        PlantedLayerBlock.Plant plant = PlantedLayerBlock.Plant.of(there);
        BlockState planted = plant == null || eighths == 8 ? null : TerraBlocks.plantedLayer(bed, eighths, plant);
        if (planted != null) {
            if (plant.kelp() ? !(level.getBlockState(up).getBlock() instanceof GrowingPlantBlock) : plant.tall() && !level.getBlockState(up).is(there.getBlock())) return;
            level.setBlock(at, planted, 2);
            if (plant.tall()) level.setBlock(up, (plant == PlantedLayerBlock.Plant.TALL_SEAGRASS ? TerraBlocks.TALL_SEAGRASS_TOP : TerraBlocks.TALL_EELGRASS_TOP).get().defaultBlockState(), 2);
        } else if (eighths >= 4) {
            lift(level, at, bed, there);
        }
    }

    /** A whole block of ground under what stands there. */
    private static void lift(WorldGenLevel level, BlockPos at, BlockState bed, BlockState there) {
        BlockPos up = at.above(), top = up.above();
        if (there.getBlock() instanceof GrowingPlantBlock) { // kelp: its lowest block gives way
            if (level.getBlockState(up).getBlock() instanceof GrowingPlantBlock) level.setBlock(at, bed, 2);
        } else if (there.getBlock() instanceof VegetationBlock && there.getFluidState().isSource()) {
            boolean tall = there.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
            BlockState upper = level.getBlockState(up);
            if (tall ? !upper.is(there.getBlock()) || !level.getBlockState(top).is(Blocks.WATER) : !upper.is(Blocks.WATER)) return;
            level.setBlock(at, bed, 2);
            level.setBlock(up, there, 2);
            if (tall) level.setBlock(top, there.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 2);
        }
    }
}
