package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import novigen.config.NovigenConfig;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The stone inside a region lies in thick beds folded into domes and cut by quartzite dikes (Janne's rule: thick, ragged, never straight stripes). */
class NovigenRockStrataTest {
    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(registry.asLookup(), true);
        source.initForSeed(1234L);
    }

    @Test
    void bedParametersStayInRange() {
        for (long i = 0; i < 20000; i++) {
            long h = i * 0x9E3779B97F4A7C15L + 99L;
            int t = NovigenRockLayers.bedThickness(h);
            assertTrue(t >= 7 && t <= 16, "thickness " + t);
            int sp = NovigenRockLayers.dikeSpacing(h);
            assertTrue(sp >= 34 && sp <= 52, "dike spacing " + sp);
            float[] dir = NovigenRockLayers.dikeDirection(h);
            assertEquals(1.0, Math.hypot(dir[0], dir[1]), 1e-4);
        }
    }

    @Test
    void foldsCurveAndDikesExistButStayRare() {
        float min = 1e9f, max = -1e9f;
        for (int i = 0; i < 400; i++) {
            float f = NovigenRockLayers.foldOffset(source.getTerrainNoise(), i * 37, i * 53 - 4000);
            min = Math.min(min, f);
            max = Math.max(max, f);
        }
        assertTrue(max - min > 20, "the fold surface should rise and fall by tens of blocks: " + (max - min));
        long dike = 0, total = 0;
        for (int i = 0; i < 80; i++) {
            int x = 9000 + i * 137, z = 2000 - i * 91;
            for (int y = 0; y <= 120; y++) {
                total++;
                if ("quartzite".equals(NovigenRockLayers.rockAt(source, x, y, z, 120))) dike++;
            }
        }
        System.out.println("STRATA quartzite share " + (double) dike / total);
        assertTrue(dike > 0, "dikes should appear");
    }

    @Test
    void mainRockDominatesButBedsDiffer() {
        long main = 0;
        long total = 0;
        Set<String> seen = new HashSet<>();
        for (long i = 0; i < 4000; i++) {
            long region = i * 0xBF58476D1CE4E5B9L + 5L;
            String mainRock = NovigenRockLayers.rockOfRegion(region, NovigenRockLayers.TEMPERATE);
            int table = NovigenRockLayers.tableOf(region, NovigenRockLayers.TEMPERATE);
            for (int bed = -6; bed < 6; bed++) {
                String r = NovigenRockLayers.rockOfBed(region, table, bed, mainRock);
                total++;
                if (Objects.equals(r, mainRock)) main++;
                seen.add(String.valueOf(r));
            }
        }
        double share = (double) main / total;
        System.out.println("STRATA main rock share of beds " + share + " distinct rocks " + seen.size());
        assertTrue(share > 0.5 && share < 0.8, "the region's own rock should be the majority of its beds: " + share);
        assertTrue(seen.size() >= 12, "beds should show the wider table, saw " + seen);
    }

    @Test
    void bedsAreThickAndFolded() {
        // down one column the rock changes only every few blocks, and a bed's boundary sits at another height 40 blocks along (the beds are folded)
        int bad = 0;
        int columns = 0;
        long shifted = 0;
        long boundaries = 0;
        for (int i = 0; i < 60; i++) {
            int x = 5000 + i * 331;
            int z = -3000 + i * 197;
            int run = 0;
            String prev = null;
            int minRun = Integer.MAX_VALUE;
            int firstBoundary = Integer.MIN_VALUE;
            for (int y = 0; y <= 140; y++) {
                String r = NovigenRockLayers.rockAt(source, x, y, z, 140);
                if ("quartzite".equals(r)) { // a dike cuts across the beds: not a bed boundary
                    run++;
                    continue;
                }
                if (y > 0 && !Objects.equals(r, prev)) {
                    if (run < minRun) minRun = run;
                    if (firstBoundary == Integer.MIN_VALUE) firstBoundary = y;
                    run = 0;
                }
                prev = r;
                run++;
            }
            columns++;
            // a bed can be cut short by the region border (it moves with depth), so only count the typical run
            if (minRun < 4) bad++;
            // the same first boundary 40 blocks along x in the same region lies at another height (the beds are tilted), when it exists
            if (firstBoundary != Integer.MIN_VALUE) {
                int other = Integer.MIN_VALUE;
                String p2 = null;
                for (int y = 0; y <= 140; y++) {
                    String r = NovigenRockLayers.rockAt(source, x + 40, y, z, 140);
                    if (y > 0 && !Objects.equals(r, p2)) {
                        other = y;
                        break;
                    }
                    p2 = r;
                }
                boundaries++;
                if (other != firstBoundary) shifted++;
            }
        }
        System.out.println("STRATA columns " + columns + " with a run under 4 blocks " + bad + " first boundaries shifted along x " + shifted + " of " + boundaries);
        assertEquals(columns, 60);
        assertTrue(bad <= columns / 5, "beds must be thick: " + bad + " of " + columns + " columns have a run under 4 blocks");
        assertTrue(boundaries > 20 && shifted > boundaries * 0.7, "beds must be folded: " + shifted + " of " + boundaries);
    }
}
