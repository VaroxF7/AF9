package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Fallen logs on forest floors, a feature of GT:NH's Realistic Terrain Generation (RTG) that Novigen lacks.
 *
 * <p>RTG gates fallen trees with a slow regional noise plus a random chance; this follows the same idea: logs come in
 * drifts (regional noise), lie flat along X or Z on firm ground, and may carry a few leaves where branches fell.
 * Written fresh for this mod, not copied from RTG.
 */
public final class AshfallFallenTrees {

    private AshfallFallenTrees() {}

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, AshfallBiomeSource biomeSource, int seaLevel,
            RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomeSource.getTerrainNoise();
        Holder<Biome> centerBiome = biomeSource.getBiomeAtBlock(minX + 8, minZ + 8);
        float density = AshfallTrees.biomeTreeDensity(centerBiome);
        if (density < 0.12f) return; // only real forests

        // RTG-style drift noise: logs gather in some stretches of forest and are absent from others
        float drift = noise.noise2(chunkPos.x() / 6.0f + 17.0f, chunkPos.z() / 6.0f - 9.0f) * 5.0f + 0.8f;
        if (drift <= 0.0f || rand.nextInt(3) != 0) return;

        int attempts = 1 + (drift > 3.0f ? 1 : 0);
        for (int i = 0; i < attempts; i++) {
            int x = minX + 2 + rand.nextInt(12);
            int z = minZ + 2 + rand.nextInt(12);
            Holder<Biome> biome = biomeSource.getBiomeAtBlock(x, z);
            if (AshfallTrees.biomeTreeDensity(biome) < 0.12f) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel + 1) continue;
            placeLog(level, new BlockPos(x, y, z), rand, logFor(biome));
        }
    }

    private static Block logFor(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        if (path.contains("birch")) return Blocks.BIRCH_LOG;
        if (path.contains("dark") || path.contains("woodland")) return Blocks.DARK_OAK_LOG;
        if (path.contains("taiga") || path.contains("conifer") || path.contains("fir") || path.contains("spruce")
                || path.contains("pine") || path.contains("redwood") || path.contains("siberian")) {
            return Blocks.SPRUCE_LOG;
        }
        if (path.contains("jungle") || path.contains("rainforest") || path.contains("tropic")) return Blocks.JUNGLE_LOG;
        if (path.contains("savanna") || path.contains("acacia")) return Blocks.ACACIA_LOG;
        return Blocks.OAK_LOG;
    }

    private static boolean firm(WorldGenLevel level, BlockPos below) {
        BlockState s = level.getBlockState(below);
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.COARSE_DIRT)
                || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.MOSS_BLOCK);
    }

    private static void placeLog(WorldGenLevel level, BlockPos start, RandomSource rand, Block logBlock) {
        int length = 3 + rand.nextInt(4); // 3..6
        Direction dir = rand.nextBoolean() ? Direction.EAST : Direction.SOUTH;
        BlockState log = logBlock.defaultBlockState().setValue(RotatedPillarBlock.AXIS, dir.getAxis());
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        // Every cell must rest on firm ground with air above it (no logs hanging over cliffs or on trees)
        for (int i = 0; i < length; i++) {
            p.set(start.getX() + dir.getStepX() * i, start.getY(), start.getZ() + dir.getStepZ() * i);
            if (!level.getBlockState(p).isAir() && !level.getBlockState(p).canBeReplaced()) return;
            if (!firm(level, p.below())) return;
        }
        for (int i = 0; i < length; i++) {
            p.set(start.getX() + dir.getStepX() * i, start.getY(), start.getZ() + dir.getStepZ() * i);
            level.setBlock(p, log, 2);
            // moss / mushroom on top now and then, like a rotting log
            if (rand.nextInt(6) == 0) {
                BlockPos above = p.above();
                if (level.getBlockState(above).isAir()) {
                    level.setBlock(above, (rand.nextBoolean() ? Blocks.BROWN_MUSHROOM : Blocks.MOSS_CARPET).defaultBlockState(), 2);
                }
            }
        }
    }
}
