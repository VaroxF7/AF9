package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.util.NoiseGenerator;

/**
 * Life and clutter on and around mountain ranges: alpine meadow plants (tufts, ferns, flowers, dwarf shrubs, moss),
 * and boulders cut from the local rock strata (with snow caps above the snow line). Runs after the biome features, inside
 * the chunk, and only where {@link NovigenMountains#mountainMask} or the height says this is mountain country.
 * The terrain and the rock/snow surface themselves are in {@link NovigenColumns} (shared with SeedGen); this is feature
 * decoration, which LODs do not show.
 */
public final class NovigenMountainLife {

    private NovigenMountainLife() {}

    private static final Block[] ALPINE_FLOWERS = {
            Blocks.CORNFLOWER, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.ALLIUM,
            Blocks.LILY_OF_THE_VALLEY, Blocks.DANDELION, Blocks.BLUE_ORCHID
    };

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int cx = minX + 8;
        int cz = minZ + 8;
        NoiseGenerator noise = biomes.getTerrainNoise();
        float mask = NovigenMountains.mountainMask(noise, cx, cz);
        int centerH = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, cx, cz);
        if (mask < 0.06f && centerH < seaLevel + 45) return;

        float temp = (float) biomes.climateAt(cx, cz)[0];
        int treeLine = seaLevel + 88 + Math.round(Math.max(-0.6f, Math.min(0.8f, temp)) * 30.0f);
        int snowLine = seaLevel + 84 + Math.round(Math.max(-0.6f, Math.min(0.8f, temp)) * 36.0f);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // boulders: more of them in the range itself than on its foothills
        int boulders = mask > 0.3f ? 1 + rand.nextInt(3) : (rand.nextInt(3) == 0 ? 1 : 0);
        for (int i = 0; i < boulders; i++) {
            int bx = minX + 4 + rand.nextInt(8);
            int bz = minZ + 4 + rand.nextInt(8);
            int by = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz);
            if (by <= seaLevel + 2 || by >= level.getMaxBuildHeight() - 12) continue;
            pos.set(bx, by - 1, bz);
            BlockState ground = level.getBlockState(pos);
            if (ground.isAir() || !ground.getFluidState().isEmpty()) continue;
            placeBoulder(level, noise, bx, by, bz, seaLevel, snowLine, rand);
        }

        // alpine meadow plants on the gentle ground between the foothills and the treeline
        int lowLine = seaLevel + 22;
        int attempts = 12 + (mask > 0.25f ? 16 : 0);
        for (int i = 0; i < attempts; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y < lowLine || y > treeLine || y >= level.getMaxBuildHeight() - 4) continue;
            pos.set(x, y - 1, z);
            BlockState ground = level.getBlockState(pos);
            if (!ground.is(BlockTags.DIRT) || ground.is(Blocks.MYCELIUM) || ground.is(Blocks.MUD)) continue;
            pos.set(x, y, z);
            if (!level.getBlockState(pos).isAir()) continue;

            float f = (y - lowLine) / (float) Math.max(1, treeLine - lowLine); // 0 low .. 1 treeline
            float cluster = noise.noise2(x / 9.0f + 211.0f, z / 9.0f - 77.0f);
            float roll = rand.nextFloat() - (cluster > 0.2f ? 0.08f : 0.0f);
            if (roll < 0.34f) {
                level.setBlock(pos, Blocks.GRASS.defaultBlockState(), 2);
            } else if (roll < 0.50f) {
                level.setBlock(pos, ALPINE_FLOWERS[rand.nextInt(ALPINE_FLOWERS.length)].defaultBlockState(), 2);
            } else if (roll < 0.60f) {
                level.setBlock(pos, Blocks.FERN.defaultBlockState(), 2);
            } else if (roll < 0.72f) {
                // dwarf shrub (krummholz): a low bush of persistent leaves, azalea in the warmer ranges
                if (temp > 0.05f && rand.nextBoolean()) {
                    level.setBlock(pos, Blocks.AZALEA.defaultBlockState(), 2);
                } else {
                    BlockState leaves = Blocks.SPRUCE_LEAVES.defaultBlockState()
                            .setValue(LeavesBlock.PERSISTENT, true).setValue(LeavesBlock.DISTANCE, 1);
                    level.setBlock(pos, leaves, 2);
                    if (f < 0.7f && rand.nextInt(3) == 0) {
                        pos.set(x, y + 1, z);
                        if (level.getBlockState(pos).isAir()) level.setBlock(pos, leaves, 2);
                    }
                }
            } else if (roll < 0.80f) {
                // moss patch
                level.setBlock(pos, Blocks.MOSS_CARPET.defaultBlockState(), 2);
                if (rand.nextInt(3) == 0) {
                    pos.set(x, y - 1, z);
                    level.setBlock(pos, Blocks.MOSS_BLOCK.defaultBlockState(), 2);
                }
            } else if (roll < 0.88f && f < 0.75f) {
                BlockPos above = pos.above();
                if (level.getBlockState(above).isAir()) {
                    DoublePlantBlock.placeAt(level, Blocks.TALL_GRASS.defaultBlockState(), pos, 2);
                }
            }
        }
    }

    /**
     * A boulder cut from the local rock: a lumpy ellipsoid, half buried, built from the strata blocks of
     * {@link NovigenColumns#rockBlock} (mossy cobblestone low down in the damp, snow layers on top above the snow line).
     * Stays inside its chunk (centre 4..11, radius at most 3.4).
     */
    private static void placeBoulder(WorldGenLevel level, NoiseGenerator noise, int cx, int groundY, int cz, int seaLevel, int snowLine, RandomSource rand) {
        float rx = 1.5f + rand.nextFloat() * 1.5f;
        float rz = Math.min(3.4f, rx * (0.8f + rand.nextFloat() * 0.4f));
        float ry = rx * (0.6f + rand.nextFloat() * 0.3f);
        int cy = groundY + (int) Math.floor(ry * 0.25f); // sunk into the ground
        int ir = 4;
        int[] topY = new int[(2 * ir + 1) * (2 * ir + 1)];
        java.util.Arrays.fill(topY, Integer.MIN_VALUE);
        boolean mossy = groundY < seaLevel + 45;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -ir; dx <= ir; dx++) {
            for (int dz = -ir; dz <= ir; dz++) {
                for (int dy = -ir; dy <= ir; dy++) {
                    float d = (dx * dx) / (rx * rx) + (dy * dy) / (ry * ry) + (dz * dz) / (rz * rz) + rand.nextFloat() * 0.25f;
                    if (d > 1.0f) continue;
                    int x = cx + dx;
                    int y = cy + dy;
                    int z = cz + dz;
                    p.set(x, y, z);
                    BlockState cur = level.getBlockState(p);
                    boolean replace = cur.getFluidState().isEmpty() && (cur.isAir() || cur.canBeReplaced() || cur.is(BlockTags.DIRT)
                            || cur.is(Blocks.SNOW) || cur.is(Blocks.SNOW_BLOCK));
                    if (!replace) continue;
                    BlockState rock = NovigenColumns.rockBlock(noise, x, z, y, seaLevel);
                    if (rock.is(Blocks.GRAVEL)) rock = Blocks.COBBLESTONE.defaultBlockState();
                    if (mossy && rock.is(Blocks.COBBLESTONE) && rand.nextInt(3) == 0) rock = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
                    level.setBlock(p, rock, 2);
                    int idx = (dx + ir) * (2 * ir + 1) + (dz + ir);
                    if (y > topY[idx]) topY[idx] = y;
                }
            }
        }
        if (groundY > snowLine - 8) {
            for (int dx = -ir; dx <= ir; dx++) {
                for (int dz = -ir; dz <= ir; dz++) {
                    int top = topY[(dx + ir) * (2 * ir + 1) + (dz + ir)];
                    if (top == Integer.MIN_VALUE || rand.nextInt(10) < 3) continue;
                    p.set(cx + dx, top + 1, cz + dz);
                    if (level.getBlockState(p).isAir()) {
                        level.setBlock(p, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1 + rand.nextInt(3)), 2);
                    }
                }
            }
        }
    }
}
