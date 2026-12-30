package com.ashfall.terrain.hydrology;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.AshfallBlocks;
import com.ashfall.terrain.api.HydrologyKind;
import com.ashfall.terrain.api.HydrologySample;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;
import com.ashfall.terrain.worldgen.AshfallColumns;
import com.ashfall.terrain.worldgen.AshfallTerrain;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Clean-room unit tests verifying {@link WatershedGraph} determinism, strict monotonic downhill flow,
 * cycle-freedom, alpine lake depression filling, and waterfall/cascade detection.
 */
class WatershedGraphTest {

    @Test
    void watershedFlowIsStrictlyMonotonicDownhillAndAcyclicOnRealTerrain() {
        long seed = 20260401L;
        int seaLevel = 63;
        NoiseGenerator noise = new OpenSimplexNoise(seed);
        ContinentalNoise continents = new ContinentalNoise(seed);

        WatershedGraph.WatershedTile tile = WatershedGraph.buildTile(
                seed, 0, 0, seaLevel,
                (wx, wz) -> AshfallTerrain.computeHeight(noise, continents, wx, wz, seaLevel));

        int streamCells = 0;
        int monotonicSteps = 0;
        int n = WatershedGraph.GRID_SIZE;

        for (int cz = 0; cz < n; cz++) {
            for (int cx = 0; cx < n; cx++) {
                byte k = tile.gridKind(cx, cz);
                if (k != HydrologyKind.STREAM.code()
                        && k != HydrologyKind.RIVER.code()
                        && k != HydrologyKind.WATERFALL.code()) {
                    continue;
                }
                streamCells++;

                // Trace downstream from this cell and assert:
                // 1) No cycles (never revisits a cell)
                // 2) Water surface elevation is monotonically non-increasing downstream
                Set<Integer> visited = new HashSet<>();
                int x = cx;
                int z = cz;
                int prevWaterY = tile.gridWaterY(x, z);
                int steps = 0;

                while (steps++ < n * n) {
                    int key = z * n + x;
                    assertTrue(visited.add(key), "Cycle detected in WatershedGraph at cell (" + x + "," + z + ")");

                    byte dir = tile.gridFlowDir(x, z);
                    if (dir < 0 || dir >= 8) break;

                    int nx = x + WatershedGraph.DX[dir];
                    int nz = z + WatershedGraph.DZ[dir];
                    if (nx < 0 || nz < 0 || nx >= n || nz >= n) break;

                    int nextWaterY = tile.gridWaterY(nx, nz);
                    if (nextWaterY == Integer.MIN_VALUE) break;

                    assertTrue(nextWaterY <= prevWaterY,
                            "Downhill flow went UPHILL from (" + x + "," + z + ") y=" + prevWaterY
                                    + " to (" + nx + "," + nz + ") y=" + nextWaterY);
                    monotonicSteps++;
                    prevWaterY = nextWaterY;
                    x = nx;
                    z = nz;
                }
            }
        }

        assertTrue(streamCells > 20, "Expected realistic stream network in 512x512 tile, found " + streamCells + " cells");
        assertTrue(monotonicSteps > 15, "Expected traced downstream transitions, found " + monotonicSteps);
    }

    @Test
    void syntheticMountainBowlDetectsAlpineLakeAndSpillwayStream() {
        int seaLevel = 63;
        // Sloping highland with an enclosed circular alpine bowl centered at (256, 256)
        WatershedGraph.HeightSampler bowlDem = (wx, wz) -> {
            double baseSlope = 140.0 - (wx / 14.0); // descends smoothly toward +X
            double dx = wx - 256.0;
            double dz = wz - 256.0;
            double r = Math.hypot(dx, dz);
            double rim = r < 48.0 ? 12.0 * Math.cos((r - 36.0) / 12.0 * Math.PI * 0.5) : 0.0;
            double basin = r < 30.0 ? -14.0 * (1.0 - (r / 30.0) * (r / 30.0)) : 0.0;
            return (int) Math.round(baseSlope + Math.max(0.0, rim) + basin);
        };

        WatershedGraph.WatershedTile tile = WatershedGraph.buildTile(77L, 0, 0, seaLevel, bowlDem);

        int lakeCells = 0;
        int streamCells = 0;
        for (int cz = 0; cz < WatershedGraph.GRID_SIZE; cz++) {
            for (int cx = 0; cx < WatershedGraph.GRID_SIZE; cx++) {
                HydrologySample s = tile.sampleCell(cx, cz);
                if (s.kind() == HydrologyKind.ALPINE_LAKE) {
                    lakeCells++;
                    assertTrue(s.waterSurfaceY() > seaLevel + 4);
                    assertTrue(s.bedY() < s.waterSurfaceY());
                } else if (s.kind() == HydrologyKind.STREAM || s.kind() == HydrologyKind.RIVER || s.kind() == HydrologyKind.WATERFALL) {
                    streamCells++;
                }
            }
        }

        assertTrue(lakeCells >= WatershedGraph.MIN_ALPINE_LAKE_CELLS,
                "Expected enclosed mountain bowl to form an alpine lake, found " + lakeCells + " cells");
        assertTrue(streamCells > 0, "Expected drainage streams down the mountain slope");
    }

    @Test
    void syntheticCliffDropTriggersWaterfallCascade() {
        int seaLevel = 63;
        // Steep V-shaped valley channeling flow straight over a sheer 24-block cliff at wx = 256
        WatershedGraph.HeightSampler cliffDem = (wx, wz) -> {
            int valleyWall = (int) Math.round(Math.abs(wz - 256.0) * 0.45);
            int longitudinal = wx < 256 ? (150 - wx / 16) : (102 - (wx - 256) / 16);
            return longitudinal + valleyWall;
        };

        WatershedGraph.WatershedTile tile = WatershedGraph.buildTile(99L, 0, 0, seaLevel, cliffDem);

        int waterfallCells = 0;
        for (int cz = 0; cz < WatershedGraph.GRID_SIZE; cz++) {
            for (int cx = 0; cx < WatershedGraph.GRID_SIZE; cx++) {
                HydrologySample s = tile.sampleCell(cx, cz);
                if (s.kind() == HydrologyKind.WATERFALL) {
                    waterfallCells++;
                    assertTrue(s.cascade(), "Waterfall cell must have cascade=true");
                    assertTrue(s.flowDirIndex() >= 0 && s.flowDirIndex() < 8);
                    assertTrue(s.bedY() < s.waterSurfaceY());
                }
            }
        }

        assertTrue(waterfallCells > 0, "Expected cliff valley to produce waterfall/cascade cells");
    }

    @Test
    void tileSamplingIsDeterministicAcrossCallsAndCacheClears() {
        long seed = 424242L;
        int seaLevel = 63;

        HydrologySample first = WatershedGraph.sampleBlock(seed, 128, 192, seaLevel);
        WatershedGraph.clearCache();
        HydrologySample second = WatershedGraph.sampleBlock(seed, 128, 192, seaLevel);

        assertEquals(first, second, "WatershedGraph must be 100% deterministic across cache clears");
        assertFalse(first == null);

        // Verify different seeds produce distinct macro-tile discharge distributions
        WatershedGraph.WatershedTile t1 = WatershedGraph.getOrBuildTile(111L, 0, 0, seaLevel);
        WatershedGraph.WatershedTile t2 = WatershedGraph.getOrBuildTile(222L, 0, 0, seaLevel);
        boolean anyDiff = false;
        for (int i = 0; i < WatershedGraph.GRID_SIZE && !anyDiff; i += 4) {
            if (t1.gridDischarge(i, i) != t2.gridDischarge(i, i)) {
                anyDiff = true;
            }
        }
        assertTrue(anyDiff, "Different seeds should produce distinct watersheds");
    }

    @Test
    void hydrologyCarverPlacesDirectionalWaterAndClearsHeadroom() {
        int minY = -64;
        int height = 256;
        int maxY = minY + height - 1;
        BlockState[] states = new BlockState[height];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        AshfallColumns.ArrayColumn col = new AshfallColumns.ArrayColumn(states, minY);
        AshfallColumns.fillTerrain(col, 10, 20, 95, minY, 63);

        HydrologySample waterfall = new HydrologySample(
                HydrologyKind.WATERFALL, 93, 88, (byte) 2, 1.0f, 0.0f, 48.0f, true);
        HydrologyCarver.carveColumn(col, waterfall, 95, minY, maxY, 63);

        // Bed should be sealed cobblestone
        assertEquals(Blocks.COBBLESTONE, col.get(88).getBlock());
        // Water column should use DirectionalWaterBlock with flowDir=2, cascade=true
        BlockState water = col.get(93);
        assertEquals(AshfallBlocks.DIRECTIONAL_WATER.get(), water.getBlock());
        assertEquals(2, water.getValue(DirectionalWaterBlock.FLOW_DIR));
        assertTrue(water.getValue(DirectionalWaterBlock.CASCADE));
        // Headroom above water surface must be carved air
        assertTrue(col.get(94).isAir());
        assertTrue(col.get(95).isAir());
    }

    @Test
    void hydrologyCarverNeverBuildsFloatingSkyAqueductAboveTerrainSurface() {
        int minY = -64;
        int height = 256;
        int maxY = minY + height - 1;
        BlockState[] states = new BlockState[height];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        AshfallColumns.ArrayColumn col = new AshfallColumns.ArrayColumn(states, minY);
        int meadowSurfaceY = 68;
        AshfallColumns.fillTerrain(col, 10, 20, meadowSurfaceY, minY, 63);

        // Simulate a mismatched/flooded sample 40 blocks above the actual terrain surface
        HydrologySample floatingRiver = new HydrologySample(
                HydrologyKind.RIVER, 112, 110, (byte) 4, 0.0f, 1.0f, 120.0f, false);
        HydrologyCarver.carveColumn(col, floatingRiver, meadowSurfaceY, minY, maxY, 63);

        for (int y = meadowSurfaceY + 1; y <= maxY; y++) {
            assertTrue(col.get(y).isAir(), "Expected air at y=" + y + " above surface, found " + col.get(y));
        }
    }
}
