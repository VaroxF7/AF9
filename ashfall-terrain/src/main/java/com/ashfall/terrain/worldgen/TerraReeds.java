package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Sugar cane stands IN the water: the base block is waterlogged, the water is exactly one block deep (water above it
 * means the cane cannot stand there), and the stalks grow up to 3 high into the air. They come in patches of five to
 * ten stalks in the shallows of warm and temperate climates; cold climates have none. The waterlogged sugar cane state
 * comes from the AF9 Core mixin (SugarCaneWaterloggedMixin); without it nothing is placed.
 */
public final class TerraReeds {

    /** Climate temperature at and below which no sugar cane grows. */
    public static final float MIN_TEMP = 0.0f;

    private TerraReeds() {}

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        BlockState cane = Blocks.SUGAR_CANE.defaultBlockState();
        if (!cane.hasProperty(BlockStateProperties.WATERLOGGED)) return;
        BlockState base = cane.setValue(BlockStateProperties.WATERLOGGED, true);
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < 6; attempt++) {
            int cx = minX + 4 + rand.nextInt(8);
            int cz = minZ + 4 + rand.nextInt(8);
            if (!shallow(level, cx, cz, pos) || rand.nextInt(2) != 0) continue;
            double[] climate = biomes.climateAt(cx, cz);
            if (climate[0] <= MIN_TEMP) continue; // cold climates: no sugar cane at all
            int want = 5 + rand.nextInt(6);
            for (int i = 0; i < 24 && want > 0; i++) {
                int x = cx + rand.nextInt(7) - 3;
                int z = cz + rand.nextInt(7) - 3;
                if (x < minX || x > minX + 15 || z < minZ || z > minZ + 15) continue;
                if ((x - cx) * (x - cx) + (z - cz) * (z - cz) > 10) continue;
                if (!shallow(level, x, z, pos)) continue;
                if (biomes.climateAt(x, z)[0] <= MIN_TEMP) continue;
                int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                if (!level.getBlockState(pos.set(x, y, z)).is(Blocks.WATER)) continue;
                level.setBlock(pos, base, 2);
                int height = 1 + rand.nextInt(3);
                for (int h = 1; h < height; h++) {
                    pos.set(x, y + h, z);
                    if (!level.getBlockState(pos).isAir()) break;
                    level.setBlock(pos, cane, 2);
                }
                want--;
            }
        }
    }

    /** One block of still water over sand, dirt, mud, clay or gravel, with open air above it. */
    private static boolean shallow(WorldGenLevel level, int x, int z, BlockPos.MutableBlockPos pos) {
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        BlockState water = level.getBlockState(pos.set(x, y, z));
        if (!water.is(Blocks.WATER) || !water.getFluidState().isSource()) return false;
        if (!level.getBlockState(pos.set(x, y + 1, z)).isAir()) return false;
        BlockState ground = level.getBlockState(pos.set(x, y - 1, z));
        return ground.is(BlockTags.SAND) || ground.is(BlockTags.SUBSTRATE_OVERWORLD) || ground.is(Blocks.CLAY) || ground.is(Blocks.GRAVEL);
    }
}
