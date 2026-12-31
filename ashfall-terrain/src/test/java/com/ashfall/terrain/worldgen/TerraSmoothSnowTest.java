package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Snow lies on the real (unrounded) ground height: along a snowy slope the surface (block plus layers) must step by much less than the
 * whole blocks of the bare ground, the layer counts must be valid, and the height the layers follow must round to the block's own height.
 */
class TerraSmoothSnowTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(registry.asLookup(), true);
    }

    /** One column: {@code [bare ground height, snow surface in eighths of a block, 1 when the ground is snow]}. */
    private static int[] top(int wx, int wz, BlockState[] built) {
        TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
        int ground = source.heightAt(wx, wz, SEA);
        BlockState at = built[ground - MIN_Y];
        boolean snow = at.is(Blocks.SNOW_BLOCK);
        int eighths = (ground + 1) * 8;
        BlockState above = built[ground + 1 - MIN_Y];
        if (above.is(Blocks.SNOW)) {
            int layers = above.getValue(SnowLayerBlock.LAYERS);
            assertTrue(layers >= 1 && layers <= 8, "snow layers out of range: " + layers);
            eighths += layers;
        } else if (above.is(Blocks.SNOW_BLOCK)) {
            eighths += 8;
            BlockState second = built[ground + 2 - MIN_Y];
            if (second.is(Blocks.SNOW)) eighths += second.getValue(SnowLayerBlock.LAYERS);
        }
        return new int[] {ground, eighths, snow ? 1 : 0};
    }

    @Test
    void snowFollowsTheRealGroundAndSmoothsTheStairs() {
        long[] seeds = {1L, 42L, 5807981371709050635L};
        BlockState[] built = new BlockState[HEIGHT];
        long pairs = 0;
        long pairsWithBlockStep = 0;   // the bare ground steps by a whole block or more
        long pairsWithSurfaceStep = 0; // the surface (layers included) steps by 3/4 block or more
        double sqBlock = 0;
        double sqSurface = 0;
        double sumBlock = 0;
        double sumSurface = 0;
        long snowColumns = 0;
        long layered = 0;
        for (long seed : seeds) {
            source.initForSeed(seed);
            int strips = 0;
            for (int gx = -8000; gx <= 8000 && strips < 14; gx += 160) {
                for (int gz = -8000; gz <= 8000 && strips < 14; gz += 160) {
                    int[] t = top(gx, gz, built);
                    if (t[2] == 0 || t[0] < SEA + 70) continue; // a snowy mountain slope, not a snowy plain
                    strips++;
                    int[] prev = t;
                    for (int dx = 1; dx <= 96; dx++) {
                        int[] cur = top(gx + dx, gz, built);
                        if (cur[2] == 1 && prev[2] == 1) {
                            pairs++;
                            int blockStep = Math.abs(cur[0] - prev[0]);
                            double surfaceStep = Math.abs(cur[1] - prev[1]) / 8.0;
                            sumBlock += blockStep;
                            sumSurface += surfaceStep;
                            sqBlock += (double) blockStep * blockStep;
                            sqSurface += surfaceStep * surfaceStep;
                            if (blockStep >= 1) pairsWithBlockStep++;
                            if (surfaceStep >= 0.75) pairsWithSurfaceStep++;
                        }
                        if (cur[2] == 1) {
                            snowColumns++;
                            if (cur[1] % 8 != 0) layered++;
                        }
                        prev = cur;
                    }
                }
            }
        }
        System.out.println("SNOW pairs " + pairs + " snow columns " + snowColumns + " layered " + layered + " mean block step " + (sumBlock / Math.max(1, pairs))
                + " mean surface step " + (sumSurface / Math.max(1, pairs)) + " block-step pairs " + pairsWithBlockStep + " surface-step pairs " + pairsWithSurfaceStep + " sq block " + sqBlock + " sq surface " + sqSurface);
        assertTrue(pairs > 500, "the sample should hold many snow slopes, saw " + pairs);
        assertTrue(layered > snowColumns / 3, "most of the snow on slopes should carry layers: " + layered + " of " + snowColumns);
        // a slope is a slope (the mean step stays), but the layers spread it: no hard one-block risers and a smaller sum of squared steps
        assertTrue(sqSurface <= sqBlock * 0.75, "the layers should smooth the stairs: squared surface step " + sqSurface + " vs block step " + sqBlock);
        assertTrue(pairsWithSurfaceStep <= pairsWithBlockStep * 0.6, "far fewer big steps than the bare ground has: " + pairsWithSurfaceStep + " vs " + pairsWithBlockStep);
    }

    @Test
    void roundedFloatHeightIsTheBlockHeight() {
        long[] seeds = {1L, 7L};
        for (long seed : seeds) {
            source.initForSeed(seed);
            for (int i = 0; i < 4000; i++) {
                int wx = (int) ((i * 7919L) % 20000L) - 10000;
                int wz = (int) ((i * 104729L) % 20000L) - 10000;
                assertEquals(source.heightAt(wx, wz, SEA), Math.round(source.heightFAt(wx, wz, SEA)), "at " + wx + "," + wz);
            }
        }
    }
}
