package novigen.worldgen;

import org.junit.jupiter.api.Test;
import novigen.util.ContinentalNoise;
import novigen.util.NoiseGenerator;
import novigen.util.OpenSimplexNoise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NovigenTerrainRiverTest {

    @Test
    void riverChannelHasReasonableCoverageAcrossSeeds() {
        long[] seeds = { 12345L, -987654321L, 424242L };
        for (long seed : seeds) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            int total = 0;
            int riverSamples = 0;
            for (int x = -2000; x <= 2000; x += 25) {
                for (int z = -2000; z <= 2000; z += 25) {
                    total++;
                    if (NovigenTerrain.riverChannel(noise, x, z) > 0.5f) {
                        riverSamples++;
                    }
                }
            }
            double fraction = (double) riverSamples / total;
            assertTrue(
                    fraction >= 0.005 && fraction <= 0.10,
                    "Expected river coverage in [0.5%, 10%] for seed " + seed + ", got " + (fraction * 100.0) + "%");
        }
    }

    @Test
    void riversTunnelUnderTallMountainsInsteadOfSplittingPeaks() {
        NoiseGenerator noise = new OpenSimplexNoise(20260401L);
        ContinentalNoise continents = new ContinentalNoise(20260401L);
        int seaLevel = 63;
        int minY = -64;
        int height = 384;
        int surfaceRiverPoints = 0;
        int undergroundTunnelColumns = 0;
        int pillarBlocksSeen = 0;

        net.minecraft.SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        net.minecraft.world.level.block.state.BlockState[] colStates = new net.minecraft.world.level.block.state.BlockState[height];

        for (int x = -4000; x <= 4000; x += 6) {
            for (int z = -4000; z <= 4000; z += 6) {
                float channel = NovigenTerrain.riverChannel(noise, x, z);
                float mMask = NovigenTerrain.mountainMask(noise, x, z);
                if (channel > 0.5f) {
                    surfaceRiverPoints++;
                    assertTrue(
                            mMask <= 0.22f || NovigenTerrain.riverPass(noise, x, z) > 0.0f,
                            "Surface river biome inside a mountain needs the river pass at (" + x + ", " + z + "), mask=" + mMask);
                }

                if (mMask >= 0.30f && NovigenTerrain.mountainRiverDistance(noise, x, z) < 0.85f) {
                    int surfaceY = NovigenTerrain.computeHeight(noise, continents, x, z, seaLevel);
                    if (surfaceY >= seaLevel + 32) {
                        java.util.Arrays.fill(colStates, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                        NovigenColumns.ArrayColumn col = new NovigenColumns.ArrayColumn(colStates, minY);
                        NovigenColumns.fillTerrain(col, x, z, surfaceY, minY, seaLevel);
                        NovigenColumns.carveMountainRiver(col, noise, x, z, surfaceY, seaLevel);

                        boolean hasTunnelAir = false;
                        boolean hasTunnelWater = false;
                        boolean hasSolidRoof = !col.get(surfaceY).isAir();
                        int solidInCave = 0;
                        for (int y = seaLevel + 1; y <= seaLevel + 10; y++) {
                            if (col.get(y).isAir()) hasTunnelAir = true;
                            else if (col.get(y).is(net.minecraft.world.level.block.Blocks.STONE)) solidInCave++;
                        }
                        if (col.get(seaLevel).is(net.minecraft.world.level.block.Blocks.WATER)) {
                            hasTunnelWater = true;
                        }
                        if (hasTunnelAir && hasTunnelWater && hasSolidRoof) {
                            undergroundTunnelColumns++;
                        } else if (!hasTunnelAir && solidInCave == 10 && hasSolidRoof && NovigenTerrain.riverBlockDistance(noise, x, z) >= 4.8f) {
                            // Column inside a natural stone support pillar
                            pillarBlocksSeen++;
                        }
                    }
                }
            }
        }
        assertTrue(surfaceRiverPoints > 20, "Expected surface river points, found " + surfaceRiverPoints);
        assertTrue(undergroundTunnelColumns > 10, "Expected subterranean mountain river tunnels under peaks, found " + undergroundTunnelColumns);
        assertTrue(pillarBlocksSeen > 0, "Expected natural stone support pillars inside mountain river caverns, found " + pillarBlocksSeen);

        // Verify river centerlines entering mountains never hit a dry barrier/dam (water at seaLevel and >= 6 blocks headroom above)
        int checkedCenterlineInMountains = 0;
        for (int x = -4000; x <= 4000; x += 8) {
            for (int z = -4000; z <= 4000; z += 8) {
                if (NovigenTerrain.riverBlockDistance(noise, x, z) >= 2.0f) continue;
                float mMask = NovigenTerrain.mountainMask(noise, x, z);
                if (mMask < 0.14f) continue;
                int surfaceY = NovigenTerrain.computeHeight(noise, continents, x, z, seaLevel);
                if (surfaceY <= seaLevel) continue;
                checkedCenterlineInMountains++;
                java.util.Arrays.fill(colStates, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                NovigenColumns.ArrayColumn col = new NovigenColumns.ArrayColumn(colStates, minY);
                NovigenColumns.fillTerrain(col, x, z, surfaceY, minY, seaLevel);
                NovigenColumns.carveMountainRiver(col, noise, x, z, surfaceY, seaLevel);
                assertTrue(col.get(seaLevel).is(net.minecraft.world.level.block.Blocks.WATER),
                        "River centerline entering mountain must stay water at seaLevel at (" + x + ", " + z + "), surfaceY=" + surfaceY + ", mMask=" + mMask);
                for (int y = seaLevel + 1; y <= seaLevel + 6; y++) {
                    assertTrue(col.get(y).isAir(),
                            "River centerline entering mountain must stay unobstructed at y=" + y + " (" + x + ", " + z + "), surfaceY=" + surfaceY);
                }
            }
        }
        assertTrue(checkedCenterlineInMountains > 10, "Expected centerline points entering mountains, found " + checkedCenterlineInMountains);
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
                float channel = NovigenTerrain.riverChannel(noise, x, z);
                if (channel > 0.05f) {
                    if (NovigenTerrain.effectiveCoast(noise, continents.getValue(x, z), x, z) < 2.0f) continue;
                    checkedRiverBanks++;
                    int hCenter = NovigenTerrain.computeHeight(noise, continents, x, z, seaLevel);
                    int hRight = NovigenTerrain.computeHeight(noise, continents, x + 1, z, seaLevel);
                    int hDown = NovigenTerrain.computeHeight(noise, continents, x, z + 1, seaLevel);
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

    @Test
    void riverPassOpensOnlyAboutAQuarterOfTheRangeCrossings() {
        for (long seed : new long[] { 12345L, -987654321L, 424242L, 20260401L }) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            int total = 0;
            int open = 0;
            for (int x = -8000; x <= 8000; x += 50) {
                for (int z = -8000; z <= 8000; z += 50) {
                    total++;
                    if (NovigenTerrain.riverPass(noise, x, z) > 0.5f) open++;
                }
            }
            double fraction = (double) open / total;
            assertTrue(fraction >= 0.08 && fraction <= 0.45, "River pass coverage for seed " + seed + " was " + (fraction * 100.0) + "%");
        }
    }

    @Test
    void riverGorgeCutsThroughRangesWithoutSheerWalls() {
        int seaLevel = 63;
        int centre = 0;
        int centreWet = 0;
        int maxStep = 0;
        String worst = "";
        for (long seed : new long[] { 12345L, 424242L, 20260401L, 777777L }) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            ContinentalNoise continents = new ContinentalNoise(seed);
            for (int x = -6000; x <= 6000; x += 5) {
                for (int z = -6000; z <= 6000; z += 5) {
                    float m = NovigenTerrain.mountainMask(noise, x, z);
                    if (m < 0.30f || m > 0.50f || NovigenTerrain.riverPass(noise, x, z) < 0.9f) continue;
                    float d = NovigenTerrain.riverBlockDistance(noise, x, z);
                    float w = NovigenTerrain.riverHalfWidth(noise, x, z);
                    if (d > w + 60.0f) continue;
                    if (NovigenTerrain.effectiveCoast(noise, continents.getValue(x, z), x, z) < 400.0f) continue;
                    int h = NovigenTerrain.computeHeight(noise, continents, x, z, seaLevel);
                    int step = Math.max(Math.abs(h - NovigenTerrain.computeHeight(noise, continents, x + 1, z, seaLevel)),
                            Math.abs(h - NovigenTerrain.computeHeight(noise, continents, x, z + 1, seaLevel)));
                    if (step > maxStep) {
                        maxStep = step;
                        worst = "at (" + x + "," + z + ") seed " + seed;
                    }
                    if (d < w * 0.5f) {
                        centre++;
                        if (h < seaLevel) centreWet++;
                    }
                }
            }
        }
        assertTrue(centre >= 30, "Expected river centre columns inside open ranges, found " + centre);
        assertTrue(centreWet >= centre * 0.9, "River centres in an open range must be under water: " + centreWet + " of " + centre);
        assertTrue(maxStep <= 6, "Gorge walls must not be sheer: biggest one-block step " + maxStep + " " + worst);
    }
}
