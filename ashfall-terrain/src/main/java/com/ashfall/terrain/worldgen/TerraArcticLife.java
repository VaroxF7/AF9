package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraSeaBlocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The little that grows on the Arctic's land: cotton grass in the wet hollows, lichen and dwarf heather on the stony tundra, poppies in the lee of the
 * rocks; and, with Immersive Weathering, frosted grass near the snow, frost on the bare rock and icicles under every ledge of the ice cliffs. Placed in real chunks and by SeedGen
 * alike.
 */
final class TerraArcticLife {

    private TerraArcticLife() {}

    static void populateChunk(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        BlockState cotton = TerraBlocks.state(TerraSeaBlocks.COTTON_GRASS);
        if (cotton == null) return; // registry not available (unit tests)
        BlockState poppy = TerraBlocks.state(TerraSeaBlocks.ARCTIC_POPPY), lichen = TerraBlocks.state(TerraSeaBlocks.REINDEER_LICHEN);
        BlockState heather = TerraBlocks.state(TerraBlocks.HEATHER), sedge = TerraBlocks.state(TerraBlocks.SEDGE);
        BlockState frosty = TerraIceDressing.Weathering.FROSTY_GRASS;
        NoiseGenerator n = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        for (int i = 0; i < 110; i++) {
            int x = minX + rand.nextInt(16), z = minZ + rand.nextInt(16);
            float r = rand.nextFloat();
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel + 1 || y > seaLevel + 130) continue;
            BlockState ground = level.getBlockState(p.set(x, y - 1, z));
            if (!ground.is(BlockTags.SUBSTRATE_OVERWORLD) || !level.getBlockState(p.set(x, y, z)).isAir()) continue;
            boolean green = ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.MOSS_BLOCK);
            float wet = n.noise2(x / 26.0f + 401.0f, z / 26.0f - 77.0f) + n.noise2(x / 8.0f - 13.0f, z / 8.0f + 5.0f) * 0.3f;
            BlockState plant = null;
            if (green) {
                if (wet > 0.30f && y < seaLevel + 24) plant = r < 0.55f ? cotton : r < 0.70f ? sedge : null;
                else if (y > seaLevel + 26) plant = r < 0.30f ? (frosty.isAir() ? null : frosty) : r < 0.36f ? lichen : null;
                else plant = r < 0.20f ? Blocks.SHORT_GRASS.defaultBlockState() : r < 0.32f ? heather : r < 0.40f ? lichen : r < 0.46f ? poppy : r < 0.52f ? sedge : null;
            } else if (wet < 0.0f) {
                plant = r < 0.24f ? lichen : r < 0.28f ? poppy : r < 0.31f ? heather : null;
            }
            if (plant != null && plant.canSurvive(level, p)) level.setBlock(p, plant, 2);
        }
        frost(level, n, minX, minZ, seaLevel, rand, p);
        icicles(level, biomes, n, minX, minZ, seaLevel, rand, p);
    }

    /** Hoar frost on the bare rock between the snow, in patches: on top of it and up its little steps. */
    private static void frost(WorldGenLevel level, NoiseGenerator n, int minX, int minZ, int seaLevel, RandomSource rand, BlockPos.MutableBlockPos p) {
        BlockState frost = TerraIceDressing.Weathering.FROST;
        if (frost.isAir()) return;
        for (int i = 0; i < 40; i++) {
            int x = minX + rand.nextInt(16), z = minZ + rand.nextInt(16);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel + 4 || n.noise2(x / 13.0f + 211.0f, z / 13.0f + 37.0f) < 0.34f) continue;
            if (!rock(level.getBlockState(p.set(x, y - 1, z))) || !level.getBlockState(p.set(x, y, z)).isAir()) continue;
            BlockState s = frost.setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int ax = x + d.getStepX(), az = z + d.getStepZ();
                if (ax >> 4 == minX >> 4 && az >> 4 == minZ >> 4 && rock(level.getBlockState(p.set(ax, y, az)))) s = s.setValue(MultifaceBlock.getFaceProperty(d), true);
            }
            level.setBlock(p.set(x, y, z), s, 2);
        }
    }

    private static boolean rock(BlockState s) {
        return s.is(BlockTags.MINEABLE_WITH_PICKAXE) && !s.is(BlockTags.ICE);
    }

    /** Icicles under the ledges of ice cliffs and icebergs: only where the wall steps back under a block of ice. */
    private static void icicles(WorldGenLevel level, TerraBiomeSource biomes, NoiseGenerator n, int minX, int minZ, int seaLevel, RandomSource rand, BlockPos.MutableBlockPos p) {
        BlockState icicle = TerraIceDressing.Weathering.ICICLE;
        if (icicle.isAir()) return;
        for (int i = 0; i < 24; i++) {
            int x = minX + rand.nextInt(16), z = minZ + rand.nextInt(16), length = 1 + rand.nextInt(3);
            int own = biomes.heightAt(x, z, seaLevel);
            // a wall of ice beside this column: icicles hang on its face, from a lip one block out
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int wall = biomes.heightAt(x + d.getStepX(), z + d.getStepZ(), seaLevel);
                if (wall - Math.max(own, seaLevel) < 5) continue;
                BlockState lip = level.getBlockState(p.set(x + d.getStepX(), wall, z + d.getStepZ()));
                if (!lip.is(BlockTags.ICE) && !lip.is(Blocks.SNOW_BLOCK) || n.noise2(x / 7.0f + 9.0f, z / 7.0f - 9.0f) < -0.1f) break;
                BlockState holder = Blocks.PACKED_ICE.defaultBlockState();
                if (!level.getBlockState(p.set(x, wall, z)).isAir()) break;
                level.setBlock(p, holder, 2);
                for (int k = 0; k < length; k++) {
                    if (!level.getBlockState(p.set(x, wall - 1 - k, z)).isAir()) break;
                    int left = length - 1 - k;
                    SpeleothemThickness part = left == 0 ? SpeleothemThickness.TIP : left == 1 ? SpeleothemThickness.FRUSTUM : SpeleothemThickness.BASE;
                    level.setBlock(p, icicle.setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN).setValue(PointedDripstoneBlock.THICKNESS, part), 2);
                }
                break;
            }
        }
    }
}
