package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import novigen.util.ContinentalNoise;
import novigen.util.OpenSimplexNoise;
import org.junit.jupiter.api.Test;

/** Rivers are carved, never placed: they only take ground away, all end in the sea, join instead of crossing, and are the same whoever asks first. */
class NovigenRiversTest {

    private static final long[] SEEDS = { 5807981371709050635L, 20260401L, 777777L };
    private static final int SEA = 63;

    private record World(OpenSimplexNoise noise, ContinentalNoise continents) {
        World(long seed) {
            this(new OpenSimplexNoise(seed), new ContinentalNoise(seed));
        }

        NovigenRivers.Sample river(int x, int z) {
            return NovigenRivers.at(this.noise, this.continents, x, z);
        }

        /** the coast the terrain and the rivers use: of the softened continent field, not of its raw values */
        float coast(int x, int z) {
            return NovigenTerrain.effectiveCoast(this.noise, NovigenTerrain.continentValue(this.continents, x, z), x, z);
        }

        int height(int x, int z) {
            return NovigenTerrain.computeHeight(this.noise, this.continents, x, z, SEA);
        }

        List<double[]> courses(int half) {
            return NovigenRivers.of(this.noise, this.continents).courses(-half, -half, half, half);
        }
    }

    @Test
    void carvingNeverRaisesTheGround() {
        World w = new World(SEEDS[0]);
        Random r = new Random(1);
        for (int i = 0; i < 400_000; i++) {
            int x = r.nextInt(40000) - 20000, z = r.nextInt(40000) - 20000;
            float bank = r.nextFloat() * (i % 2 == 0 ? 30.0f : 340.0f) - 20.0f, half = 1.0f + r.nextFloat() * 25.0f, bend = r.nextFloat() * 2.0f - 1.0f;
            float land = i % 3 == 0 ? r.nextFloat() * 60.0f : SEA - 2.0f + r.nextFloat() * 120.0f, depth = 1.0f + r.nextFloat() * 7.0f;
            NovigenRivers.Sample s = new NovigenRivers.Sample(bank, half, bend, 0.0f);
            assertTrue(NovigenTerrain.carveValley(w.noise, x, z, land, bank, half, SEA) <= land + 1.0e-4f, "valley");
            assertTrue(NovigenTerrain.carveChannel(land, depth, bank, half, bend, SEA) <= land + 1.0e-4f, "channel");
            assertTrue(NovigenTerrain.carveMouth(land, s, depth, -r.nextFloat() * 200.0f, SEA) <= land + 1.0e-4f, "mouth");
        }
    }

    /** Where a river passes deep water its own bed is no wall in it: just inland of the shore the river is no shallower than its bed allows and not cut off from the sea. */
    @Test
    void riversReachTheSeaWithoutASill() {
        int mouths = 0;
        for (long seed : SEEDS) {
            World w = new World(seed);
            for (double[] line : w.courses(8000)) {
                for (int k = 0; k + 3 < line.length; k += 2) {
                    int x = (int) Math.round(line[k]), z = (int) Math.round(line[k + 1]);
                    int nx = (int) Math.round(line[k + 2]), nz = (int) Math.round(line[k + 3]);
                    if ((w.coast(x, z) > 0.0f) == (w.coast(nx, nz) > 0.0f)) continue;
                    NovigenRivers.Sample s = w.river(x, z);
                    if (s.bank() > -2.0f || s.tunnel() > 0.03f) continue;
                    mouths++;
                    for (int t = 0; t <= 6; t++) {
                        int px = x + (nx - x) * t / 6, pz = z + (nz - z) * t / 6;
                        assertTrue(w.height(px, pz) < SEA, "Dry ground in the mouth of a river at " + px + ", " + pz + ", seed " + seed + ": " + w.height(px, pz));
                    }
                }
            }
        }
        assertTrue(mouths > 30, "Expected river mouths, found " + mouths);
    }

    /** The middle of a river under the open sky is always under water: no dam, no broken course. */
    @Test
    void openRiversAreNeverInterrupted() {
        int seen = 0;
        for (long seed : SEEDS) {
            World w = new World(seed);
            for (double[] line : w.courses(6000)) {
                for (int k = 0; k < line.length; k += 2) {
                    int x = (int) Math.round(line[k]), z = (int) Math.round(line[k + 1]);
                    NovigenRivers.Sample s = w.river(x, z);
                    if (s.bank() > -1.5f || s.tunnel() > 0.03f) continue;
                    seen++;
                    assertTrue(w.height(x, z) < SEA, "Dry ground in a river at " + x + ", " + z + ", seed " + seed + ": " + w.height(x, z) + ", " + s);
                }
            }
        }
        assertTrue(seen > 3000, "Expected rivers, found " + seen);
    }

    @Test
    void everyRiverEndsInTheSeaOrInAnotherRiver() {
        for (long seed : SEEDS) {
            World w = new World(seed);
            List<double[]> all = w.courses(9000);
            assertTrue(all.size() > 100, "Expected rivers, found " + all.size());
            List<double[]> others = w.courses(11000);
            for (double[] line : all) {
                double x = line[line.length - 2], z = line[line.length - 1];
                boolean joins = false;
                for (double[] other : others) {
                    if (other[0] == line[0] && other[1] == line[1]) continue;
                    for (int k = 0; k + 3 < other.length && !joins; k += 2) {
                        double ux = other[k + 2] - other[k], uz = other[k + 3] - other[k + 1];
                        double t = Math.max(0.0, Math.min(1.0, ((x - other[k]) * ux + (z - other[k + 1]) * uz) / (ux * ux + uz * uz)));
                        joins = Math.hypot(other[k] + t * ux - x, other[k + 1] + t * uz - z) < 0.01;
                    }
                }
                if (joins) continue;
                int ex = (int) Math.round(x), ez = (int) Math.round(z);
                assertTrue(w.coast(ex, ez) <= 0.0f, "A river ends on land at " + x + ", " + z + ", seed " + seed);
                assertTrue(w.height(ex, ez) < SEA, "A river ends on dry ground at " + x + ", " + z + ", seed " + seed + ": " + w.height(ex, ez));
            }
        }
    }

    /** Two rivers meet only where one flows into the other, and none runs through itself. */
    @Test
    void riversDoNotCross() {
        for (long seed : SEEDS) {
            List<double[]> all = new World(seed).courses(7000);
            List<String> crossings = new ArrayList<>();
            for (int a = 0; a < all.size(); a++) {
                double[] p = all.get(a);
                for (int b = a; b < all.size(); b++) {
                    double[] q = all.get(b);
                    if (Math.hypot(p[0] - q[0], p[1] - q[1]) > 2500.0) continue;
                    for (int i = 0; i + 3 < p.length; i += 2) {
                        for (int j = a == b ? i + 4 : 0; j + 3 < q.length; j += 2) {
                            if (cross(p, i, q, j)) crossings.add(Math.round(p[i]) + ", " + Math.round(p[i + 1]));
                        }
                    }
                }
            }
            assertTrue(crossings.isEmpty(), crossings.size() + " crossings among " + all.size() + " rivers, seed " + seed + ": " + crossings);
        }
    }

    private static boolean cross(double[] p, int i, double[] q, int j) {
        double ax = p[i], az = p[i + 1], bx = p[i + 2], bz = p[i + 3], cx = q[j], cz = q[j + 1], dx = q[j + 2], dz = q[j + 3];
        if (Math.max(ax, bx) < Math.min(cx, dx) || Math.max(cx, dx) < Math.min(ax, bx) || Math.max(az, bz) < Math.min(cz, dz) || Math.max(cz, dz) < Math.min(az, bz)) return false;
        double d1 = (bx - ax) * (cz - az) - (bz - az) * (cx - ax), d2 = (bx - ax) * (dz - az) - (bz - az) * (dx - ax);
        double d3 = (dx - cx) * (az - cz) - (dz - cz) * (ax - cx), d4 = (dx - cx) * (bz - cz) - (dz - cz) * (bx - cx);
        // where one flows into the other its last point lies on the other river: that is no crossing
        final double on = 1.0e-3;
        return Math.abs(d1) > on && Math.abs(d2) > on && Math.abs(d3) > on && Math.abs(d4) > on && d1 * d2 < 0.0 && d3 * d4 < 0.0;
    }

    /** No seam between tiles, chunks or cells: from one block to the next the bank moves by about a block. */
    @Test
    void theBankIsContinuous() {
        for (long seed : SEEDS) {
            World w = new World(seed);
            for (int line = 0; line < 60; line++) {
                int z = line * 211 - 6000;
                NovigenRivers.Sample before = w.river(-5000, z);
                for (int x = -4999; x < 5000; x++) {
                    NovigenRivers.Sample s = w.river(x, z);
                    if (Math.abs(s.bank() - before.bank()) > 3.0f) {
                        throw new AssertionError("The bank jumps from " + before + " to " + s + " at " + x + ", " + z + ", seed " + seed);
                    }
                    before = s;
                }
            }
        }
    }

    /** The answer does not depend on what was asked before: chunks may be made in any order and SeedGen starts anywhere. */
    @Test
    void isTheSameInAnyOrder() {
        World a = new World(SEEDS[0]), b = new World(SEEDS[0]);
        Random r = new Random(7);
        for (int i = 0; i < 30_000; i++) b.river(r.nextInt(30000) - 15000, r.nextInt(30000) - 15000);
        int[][] at = new int[30_000][];
        for (int i = 0; i < at.length; i++) at[i] = new int[] { r.nextInt(9000) - 4500, r.nextInt(9000) - 4500 };
        for (int[] p : at) a.river(p[0], p[1]);
        for (int i = at.length - 1; i >= 0; i--) assertEquals(a.river(at[i][0], at[i][1]), b.river(at[i][0], at[i][1]));
        float[] tile = NovigenRivers.columns(b.noise, b.continents, -700, 900, 64, 64);
        for (int i = 0; i < 64 * 64; i++) {
            NovigenRivers.Sample s = a.river(-700 + i % 64, 900 + i / 64);
            assertEquals(s, new NovigenRivers.Sample(tile[4 * i], tile[4 * i + 1], tile[4 * i + 2], tile[4 * i + 3]));
        }
    }

    /** Everything that knows a river by its biome (Streams Reflowing's stream mouths, fish, the colour of the water) finds it down to the sea, through every coast. */
    @Test
    void riversAreTheRiverBiomeDownToTheSea() {
        net.minecraft.SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        for (long seed : new long[] { SEEDS[0], SEEDS[1] }) {
            NovigenBiomeSource source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes(false).asLookup(), true);
            source.initForSeed(seed);
            int water = 0, coast = 0;
            for (double[] line : NovigenRivers.of(source.getTerrainNoise(), source.getContinents()).courses(-8000, -8000, 8000, 8000)) {
                for (int k = 0; k < line.length; k += 2) {
                    int x = (int) Math.round(line[k]), z = (int) Math.round(line[k + 1]);
                    if (NovigenTerrain.riverChannel(source.getTerrainNoise(), source.getContinents(), x, z) < 0.5f || source.arcticAt(x, z) != null) continue;
                    float shore = NovigenTerrain.effectiveCoast(source.getTerrainNoise(), NovigenTerrain.continentValue(source.getContinents(), x, z), x, z);
                    String biome = NovigenColumns.biomeId(source.getBiomeAtBlock(x, z));
                    boolean sea = shore < 0.0f && (biome.contains("ocean") || biome.equals("novigen:arctic_serene") // the frozen ocean
                            || biome.equals("minecraft:stony_shore")); // the stacks off a cliff coast
                    assertTrue(sea || biome.equals("minecraft:river") || biome.equals("minecraft:frozen_river"),
                            "A river in the biome " + biome + " at " + x + ", " + z + ", " + shore + " blocks from the sea, seed " + seed);
                    water++;
                    if (shore >= 0.0f && shore < 60.0f) coast++;
                }
            }
            assertTrue(water > 3000 && coast > 300, "Too few rivers to tell: " + water + " columns, " + coast + " at the coast, seed " + seed);
        }
    }
}
