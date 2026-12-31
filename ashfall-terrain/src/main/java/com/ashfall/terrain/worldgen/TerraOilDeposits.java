package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Underground oil: sealed blobs of GregTech's own placeable {@code gtceu:oil} inside solid rock.
 *
 * <p>
 * A deposit is a lumpy ellipsoid that only replaces plain solid rock (never air, fluid, ore, block entities or
 * anything with a tile) and is skipped when any block touching it is air or another fluid. So it never opens into a
 * cave, never floats and never starts to flow: you find it by digging into it, and a bucket or pump takes the oil.
 * Without GregTech (no {@code gtceu:oil} block) nothing is placed.
 */
final class TerraOilDeposits {
    private static final ResourceLocation OIL_ID = new ResourceLocation("gtceu", "oil");
    private static final int MIN_Y = -52;
    private static final int MAX_Y = 28;

    private TerraOilDeposits() {}

    /** One deposit per about {@code 1 / chance} chunks. */
    static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, RandomSource rand, int chance, boolean structureHere) {
        if (structureHere || rand.nextInt(chance) != 0) return;
        Block oil = ForgeRegistries.BLOCKS.getValue(OIL_ID);
        if (oil == null || oil == Blocks.AIR) return;
        BlockState oilState = oil.defaultBlockState();

        int minY = Math.max(MIN_Y, level.getMinBuildHeight() + 6);
        int cx = chunkPos.getMinBlockX() + 5 + rand.nextInt(6);
        int cz = chunkPos.getMinBlockZ() + 5 + rand.nextInt(6);
        int cy = minY + rand.nextInt(MAX_Y - minY + 1);
        int rx = 3 + rand.nextInt(3);
        int rz = 3 + rand.nextInt(3);
        int ry = 2 + rand.nextInt(2);
        // lumpy outline: a few random bumps on the radius
        float[] bump = new float[6];
        for (int i = 0; i < bump.length; i++) bump[i] = 0.8f + rand.nextFloat() * 0.4f;

        List<BlockPos> blob = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -rx; dx <= rx; dx++) {
            for (int dy = -ry; dy <= ry; dy++) {
                for (int dz = -rz; dz <= rz; dz++) {
                    float lump = bump[Math.floorMod(dx * 3 + dz * 5 + dy * 7, bump.length)];
                    float d = (dx * dx) / (float) (rx * rx) + (dz * dz) / (float) (rz * rz) + (dy * dy) / (float) (ry * ry);
                    if (d > lump * lump * 0.95f) continue;
                    p.set(cx + dx, cy + dy, cz + dz);
                    if (!isRock(level.getBlockState(p))) return; // would cut a cave, ore or something else: skip the whole deposit
                    blob.add(p.immutable());
                }
            }
        }
        if (blob.size() < 20) return;

        // every block touching the blob must be solid (rock, ore, ...) or part of the blob: no air, no other fluid
        java.util.Set<BlockPos> inside = new java.util.HashSet<>(blob);
        for (BlockPos b : blob) {
            for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
                p.set(b.getX() + dir.getStepX(), b.getY() + dir.getStepY(), b.getZ() + dir.getStepZ());
                if (inside.contains(p)) continue;
                BlockState n = level.getBlockState(p);
                if (n.isAir() || !n.getFluidState().isEmpty() || !n.canOcclude()) return;
            }
        }
        for (BlockPos b : blob) level.setBlock(b, oilState, 2);
    }

    private static boolean isRock(BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty() || s.hasBlockEntity()) return false;
        if (s.is(Blocks.BEDROCK)) return false;
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.STONE_ORE_REPLACEABLES)
                || s.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES) || s.is(Blocks.TUFF) || s.is(Blocks.CALCITE)
                || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.SAND)
                || s.is(Blocks.SANDSTONE);
    }
}
