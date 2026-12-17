package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenBlocks;
import novigen.util.NoiseGenerator;

/**
 * Underwater meadows after the idea of TerraFirmaCraft's varied sea plants (own code and textures): patches of short sea
 * lettuce, eelgrass in one and two block heights and two kelp species, chosen by the water temperature of the ocean
 * biome. Bull kelp grows long in cold and temperate seas, golden kelp in lukewarm seas, warm seas keep to low grasses
 * next to the corals. Whole patches share a species, like the flower fields on land. Server side decoration only: the
 * far LODs show the sea floor, not plants.
 */
public final class NovigenSeaLife {

    private NovigenSeaLife() {}

    private enum Species { SEA_LETTUCE, EELGRASS, TALL_EELGRASS, BULL_KELP, GOLDEN_KELP }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (NovigenBlocks.state(NovigenBlocks.EELGRASS) == null) return; // registry not available (unit tests)
        NoiseGenerator noise = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 40; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z); // first free block above the sea floor
            int depth = seaLevel - floor + 1;
            if (depth < 2) continue;
            pos.set(x, floor, z);
            if (!level.getBlockState(pos).is(Blocks.WATER)) continue;
            BlockState bed = level.getBlockState(pos.below());
            if (!(bed.is(Blocks.SAND) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.DIRT) || bed.is(Blocks.CLAY) || bed.is(Blocks.MUD))) continue;

            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
            boolean rockyCoast = path.equals("rocky_ridges"); // the sounds of a skerry coast are a cool sea too
            if (!path.contains("ocean") && !rockyCoast) continue;
            if (path.contains("frozen")) continue;
            boolean warm = path.contains("warm") && !path.contains("lukewarm");
            boolean lukewarm = path.contains("lukewarm");
            boolean cold = path.contains("cold") || rockyCoast;

            // Patches: each species has its own drift noise, a point only plants where its own patch is strong
            float patch = noise.noise2(x / 38.0f + 91.0f, z / 38.0f - 47.0f) + noise.noise2(x / 11.0f + 7.0f, z / 11.0f + 3.0f) * 0.3f;
            if (patch < 0.0f) continue;

            Species species;
            float pick = noise.noise2(x / 61.0f - 133.0f, z / 61.0f + 29.0f); // large scale species choice, about -1..1
            if (warm) {
                species = pick > 0.1f ? Species.EELGRASS : Species.SEA_LETTUCE;
            } else if (lukewarm) {
                species = pick > 0.35f ? Species.GOLDEN_KELP : pick > -0.15f ? Species.TALL_EELGRASS : Species.SEA_LETTUCE;
            } else if (cold) {
                species = pick > -0.1f ? Species.BULL_KELP : Species.EELGRASS;
            } else {
                species = pick > 0.3f ? Species.BULL_KELP : pick > -0.2f ? Species.EELGRASS : pick > -0.5f ? Species.TALL_EELGRASS : Species.SEA_LETTUCE;
            }
            // Kelp needs water to grow into; fall back to eelgrass in shallow water
            if ((species == Species.BULL_KELP || species == Species.GOLDEN_KELP) && depth < 5) species = Species.EELGRASS;
            if (species == Species.TALL_EELGRASS && depth < 3) species = Species.EELGRASS;
            // thin the kelp out so it forms forests only in the middle of its patches
            if ((species == Species.BULL_KELP || species == Species.GOLDEN_KELP) && rand.nextInt(3) != 0) continue;
            if (rand.nextInt(2) == 0) continue;

            place(level, pos, species, depth, rand);
        }
    }

    private static void place(WorldGenLevel level, BlockPos.MutableBlockPos pos, Species species, int depth, RandomSource rand) {
        switch (species) {
            case SEA_LETTUCE -> level.setBlock(pos, NovigenBlocks.SEA_LETTUCE.get().defaultBlockState(), 2);
            case EELGRASS -> level.setBlock(pos, NovigenBlocks.EELGRASS.get().defaultBlockState(), 2);
            case TALL_EELGRASS -> {
                BlockPos up = pos.above();
                if (!level.getBlockState(up).is(Blocks.WATER)) {
                    level.setBlock(pos, NovigenBlocks.EELGRASS.get().defaultBlockState(), 2);
                    return;
                }
                BlockState tall = NovigenBlocks.TALL_EELGRASS.get().defaultBlockState();
                level.setBlock(pos, tall.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.LOWER), 2);
                level.setBlock(up, tall.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.UPPER), 2);
            }
            case BULL_KELP -> kelp(level, pos, NovigenBlocks.BULL_KELP, NovigenBlocks.BULL_KELP_PLANT, depth - 1, 4 + rand.nextInt(11), rand);
            case GOLDEN_KELP -> kelp(level, pos, NovigenBlocks.GOLDEN_KELP, NovigenBlocks.GOLDEN_KELP_PLANT, depth - 1, 3 + rand.nextInt(6), rand);
        }
    }

    /** A kelp column of up to {@code maxLen} blocks that stops one block under the surface, head on top. */
    private static void kelp(WorldGenLevel level, BlockPos.MutableBlockPos start, RegistryObject<Block> head, RegistryObject<Block> body,
            int room, int maxLen, RandomSource rand) {
        int len = Math.min(room, maxLen);
        if (len < 2) return;
        BlockPos.MutableBlockPos p = start.mutable();
        int placed = 0;
        for (int h = 0; h < len; h++) {
            p.set(start.getX(), start.getY() + h, start.getZ());
            if (!level.getBlockState(p).is(Blocks.WATER) || !level.getBlockState(p.above()).is(Blocks.WATER)) break;
            placed++;
        }
        if (placed < 2) return;
        for (int h = 0; h < placed - 1; h++) {
            level.setBlock(p.set(start.getX(), start.getY() + h, start.getZ()), body.get().defaultBlockState(), 2);
        }
        level.setBlock(p.set(start.getX(), start.getY() + placed - 1, start.getZ()),
                head.get().defaultBlockState().setValue(KelpBlock.AGE, 17 + rand.nextInt(8)), 2);
    }
}
