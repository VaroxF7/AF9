package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Lush cave and dripstone cave decoration that places vanilla features directly on cave floors/ceilings.
 */
final class AshfallCaveDecor {
    private static final int SCAN = 12;

    private AshfallCaveDecor() {}

    private static Feature feature(Registry<Feature> registry, String path) {
        return registry.getOptional(Identifier.fromNamespaceAndPath("minecraft", path)).orElse(null);
    }

    private static boolean air(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir();
    }

    private static boolean solid(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isSolidRender();
    }

    private static BlockPos floorAbove(WorldGenLevel level, BlockPos from) {
        BlockPos.MutableBlockPos p = from.mutable();
        for (int i = 0; i < SCAN; i++) {
            p.move(0, -1, 0);
            if (!air(level, p)) {
                return solid(level, p) ? p.above().immutable() : null;
            }
        }
        return null;
    }

    private static BlockPos ceilingBelow(WorldGenLevel level, BlockPos from) {
        BlockPos.MutableBlockPos p = from.mutable();
        for (int i = 0; i < SCAN; i++) {
            p.move(0, 1, 0);
            if (!air(level, p)) {
                return solid(level, p) ? p.below().immutable() : null;
            }
        }
        return null;
    }

    static void populateChunk(WorldGenLevel level, ChunkGenerator generator, ChunkPos chunkPos, AshfallBiomeSource source, StructureManager structureManager, RandomSource rand) {
        Registry<Feature> registry = level.registryAccess().lookupOrThrow(Registries.FEATURE);
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = level.getMinY() + 8;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        Feature mossFloor = feature(registry, "moss_patch");
        Feature mossCeiling = feature(registry, "moss_patch_ceiling");
        Feature vines = feature(registry, "cave_vine");
        Feature vinesInMoss = feature(registry, "cave_vine_in_moss");
        Feature clay = feature(registry, "lush_caves_clay");
        Feature azalea = feature(registry, "rooted_azalea_tree");
        Feature blossom = feature(registry, "spore_blossom");
        Feature cluster = feature(registry, "dripstone_cluster");
        Feature large = feature(registry, "large_dripstone");
        Feature pointed = feature(registry, "pointed_dripstone");

        for (int i = 0; i < 220; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = minY + rand.nextInt(Math.max(1, 50 - minY + 1));
            pos.set(x, y, z);
            if (!air(level, pos)) continue;
            if (structureManager != null && !structureManager.getAllStructuresAt(pos).isEmpty()) continue;
            Holder<Biome> biome = source.caveBiomeAt(x, y, z);
            if (biome == null) continue;
            BlockPos origin = pos.immutable();

            if (biome.is(Biomes.LUSH_CAVES)) {
                BlockPos floor = floorAbove(level, origin);
                BlockPos ceiling = ceilingBelow(level, origin);
                if (floor != null) {
                    place(mossFloor, level, generator, rand, floor);
                    if (rand.nextInt(3) == 0) place(clay, level, generator, rand, floor);
                }
                if (ceiling != null) {
                    place(mossCeiling, level, generator, rand, ceiling);
                    place(rand.nextBoolean() ? vines : vinesInMoss, level, generator, rand, ceiling);
                    if (rand.nextInt(10) == 0) place(azalea, level, generator, rand, ceiling);
                    if (rand.nextInt(12) == 0) place(blossom, level, generator, rand, ceiling);
                }
            } else if (biome.is(Biomes.DRIPSTONE_CAVES)) {
                place(rand.nextInt(4) == 0 ? large : cluster, level, generator, rand, origin);
                place(pointed, level, generator, rand, origin);
                place(pointed, level, generator, rand, origin);
            }
        }
    }

    private static void place(Feature feature, WorldGenLevel level, ChunkGenerator generator, RandomSource rand, BlockPos pos) {
        if (feature == null) return;
        try {
            feature.place(level, generator, rand, pos);
        } catch (RuntimeException e) {
            // feature reached outside generation region
        }
    }
}
