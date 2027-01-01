package com.ashfall.terrain.worldgen;

import org.junit.jupiter.api.Test;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerraTerrainRiverTest {

    @Test
    void riverChannelHasReasonableCoverageAcrossSeeds() {
        long[] seeds = { 12345L, -987654321L, 424242L };
        for (long seed : seeds) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            ContinentalNoise continents = new ContinentalNoise(seed);
            int total = 0;
            int riverSamples = 0;
            for (int x = -9000; x <= 9000; x += 30) {
                for (int z = -9000; z <= 9000; z += 30) {
                    if (TerraTerrain.effectiveCoast(noise, TerraTerrain.continentValue(continents, x, z), x, z) <= 0.0f) continue;
                    total++;
                    if (TerraTerrain.riverChannel(noise, continents, x, z) > 0.5f) {
                        riverSamples++;
                    }
                }
            }
            double fraction = (double) riverSamples / total;
            assertTrue(
                    fraction >= 0.003 && fraction <= 0.03,
                    "Expected river coverage in [0.3%, 3%] of the land for seed " + seed + ", got " + (fraction * 100.0) + "%");
        }
    }

    /** The caves under the mountains: water at sea level and free air over the whole channel, from one side to the other, with rock above and pillars beside the water. */
    @Test
    void riversRunThroughMountainsWithoutABreak() {
        net.minecraft.SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        final int seaLevel = 63, minY = -64;
        var states = new net.minecraft.world.level.block.state.BlockState[384];
        int channel = 0, roofed = 0, ledges = 0, pillars = 0;
        for (long seed : new long[] { 20260401L, 5807981371709050635L }) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            ContinentalNoise continents = new ContinentalNoise(seed);
            for (double[] line : TerraRivers.of(noise, continents).courses(-7000, -7000, 7000, 7000)) {
                for (int k = 0; k < line.length; k += 2) {
                    for (int side = -20; side <= 20; side += 5) {
                        int x = (int) Math.round(line[k]) + side, z = (int) Math.round(line[k + 1]);
                        TerraRivers.Sample river = TerraRivers.at(noise, continents, x, z);
                        if (river.tunnel() < 0.05f || river.bank() >= TerraColumns.MOUNTAIN_RIVER_REACH) continue;
                        if (TerraTerrain.effectiveCoast(noise, TerraTerrain.continentValue(continents, x, z), x, z) < 2.0f) continue;
                        int surfaceY = TerraTerrain.computeHeight(noise, continents, x, z, seaLevel);
                        java.util.Arrays.fill(states, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                        var col = new TerraColumns.ArrayColumn(states, minY);
                        TerraColumns.fillTerrain(col, x, z, surfaceY, minY, seaLevel);
                        TerraColumns.carveMountainRiver(col, noise, continents, x, z, surfaceY, seaLevel);
                        String where = "at (" + x + ", " + z + "), seed " + seed + ", surface " + surfaceY + ", " + river;
                        if (river.bank() < -1.0f) {
                            channel++;
                            assertTrue(col.get(seaLevel).is(net.minecraft.world.level.block.Blocks.WATER), "No water in the channel " + where);
                            for (int y = seaLevel + 1; y <= seaLevel + TerraColumns.CAVE_HEADROOM; y++) assertTrue(col.get(y).isAir(), "Rock over the channel at y=" + y + " " + where);
                            boolean floor = false;
                            for (int y = seaLevel - 1; y >= seaLevel - 14; y--) floor |= col.get(y).is(net.minecraft.world.level.block.Blocks.STONE);
                            assertTrue(floor, "No bed under the channel " + where);
                            if (surfaceY > seaLevel + 40 && !col.get(surfaceY).isAir()) roofed++;
                        } else if (river.bank() > 4.0f && surfaceY > seaLevel + 40 && river.tunnel() > 0.9f) {
                            boolean air = false;
                            for (int y = seaLevel + 1; y <= seaLevel + 10; y++) air |= col.get(y).isAir();
                            if (air) ledges++;
                            else if (river.bank() < 6.0f) pillars++;
                        }
                    }
                }
            }
        }
        System.out.println("river caves: channel=" + channel + " roofed=" + roofed + " ledges=" + ledges + " pillars or walls=" + pillars);
        assertTrue(channel > 200, "Expected rivers in mountains, found " + channel);
        assertTrue(roofed > 50, "Expected rock over the rivers in mountains, found " + roofed);
        assertTrue(ledges > 30, "Expected ledges beside the water, found " + ledges);
        assertTrue(pillars > 0, "Expected pillars, found " + pillars);
    }

    @Test
    void riverBanksHaveSmoothValleySlopes() {
        long seed = 777777L;
        NoiseGenerator noise = new OpenSimplexNoise(seed);
        ContinentalNoise continents = new ContinentalNoise(seed);
        int seaLevel = 63;

        int maxRiverAdjacentStep = 0;
        int checkedRiverBanks = 0;
        String worstInfo = "";

        for (int x = -1500; x <= 1500; x += 12) {
            for (int z = -1500; z <= 1500; z += 12) {
                float channel = TerraTerrain.riverChannel(noise, continents, x, z);
                if (channel > 0.05f) {
                    if (TerraTerrain.effectiveCoast(noise, TerraTerrain.continentValue(continents, x, z), x, z) < 2.0f) continue;
                    checkedRiverBanks++;
                    int hCenter = TerraTerrain.computeHeight(noise, continents, x, z, seaLevel);
                    int hRight = TerraTerrain.computeHeight(noise, continents, x + 1, z, seaLevel);
                    int hDown = TerraTerrain.computeHeight(noise, continents, x, z + 1, seaLevel);
                    int step = Math.max(Math.abs(hCenter - hRight), Math.abs(hCenter - hDown));
                    if (step > maxRiverAdjacentStep) {
                        maxRiverAdjacentStep = step;
                        worstInfo = "at (" + x + "," + z + ") h=" + hCenter + " hR=" + hRight + " hD=" + hDown;
                    }
                }
            }
        }

        assertTrue(checkedRiverBanks > 50, "Expected sufficient river/bank samples, found " + checkedRiverBanks);
        assertTrue(
                maxRiverAdjacentStep <= 10, // rivers are now up to 8 deep, so a bank can step a little more
                "Expected smooth per-block height transitions in/around rivers (<= 10), got " + maxRiverAdjacentStep + " " + worstInfo);
    }
}
