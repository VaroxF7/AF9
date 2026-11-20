package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

/**
 * Lush cave and dripstone cave decoration that does not depend on vanilla's per-biome feature pipeline. The cave biomes are assigned by
 * {@link NovigenBiomeSource#caveBiomeAt}, but their blocks (dripstone clusters, pointed dripstone, moss, cave vines, azalea trees,
 * spore blossoms, clay pools) did not show up in the world, so this pass places the same vanilla configured features directly: it picks
 * random cave air blocks, checks the cave biome there, scans to the floor or ceiling the way vanilla's {@code environment_scan} does and runs
 * the feature. Features that are already placed by the pipeline are harmless to repeat: every one of them only grows on air and the
 * matching stone.
 */
final class NovigenCaveDecor {
    private static final int SCAN = 12;

    private NovigenCaveDecor() {
    }

    private static ConfiguredFeature<?, ?> feature(Registry<ConfiguredFeature<?, ?>> registry, String path) {
        return registry.get(new ResourceLocation("minecraft", path));
    }

    private static boolean air(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir();
    }

    private static boolean solid(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isSolidRender(level, pos);
    }

    /** The air block just above the first solid block under {@code from} (within {@link #SCAN}), or null. */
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

    /** The air block just under the first solid block over {@code from} (within {@link #SCAN}), or null. */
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

    static void populateChunk(WorldGenLevel level, ChunkGenerator generator, ChunkPos chunkPos, NovigenBiomeSource source, StructureManager structureManager, RandomSource rand) {
        Registry<ConfiguredFeature<?, ?>> registry = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = level.getMinBuildHeight() + 8;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        ConfiguredFeature<?, ?> mossFloor = feature(registry, "moss_patch");
        ConfiguredFeature<?, ?> mossCeiling = feature(registry, "moss_patch_ceiling");
        ConfiguredFeature<?, ?> vines = feature(registry, "cave_vine");
        ConfiguredFeature<?, ?> vinesInMoss = feature(registry, "cave_vine_in_moss");
        ConfiguredFeature<?, ?> clay = feature(registry, "lush_caves_clay");
        ConfiguredFeature<?, ?> azalea = feature(registry, "rooted_azalea_tree");
        ConfiguredFeature<?, ?> blossom = feature(registry, "spore_blossom");
        ConfiguredFeature<?, ?> cluster = feature(registry, "dripstone_cluster");
        ConfiguredFeature<?, ?> large = feature(registry, "large_dripstone");
        ConfiguredFeature<?, ?> pointed = feature(registry, "pointed_dripstone");

        for (int i = 0; i < 220; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = minY + rand.nextInt(50 - minY + 1); // caves hold their biomes from the bedrock margin up to y=50
            pos.set(x, y, z);
            if (!air(level, pos)) continue;
            if (structureManager != null && structureManager.hasAnyStructureAt(pos)) continue;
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

    private static void place(ConfiguredFeature<?, ?> feature, WorldGenLevel level, ChunkGenerator generator, RandomSource rand, BlockPos pos) {
        if (feature == null) return;
        try {
            feature.place(level, generator, rand, pos);
        } catch (RuntimeException e) {
            // a feature reached outside the generation region: skip it, the next attempt picks another position
        }
    }
}
