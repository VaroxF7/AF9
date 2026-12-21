package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Ice Caverns: halls exist under icy land only, stay under the ground, are big, and their pools are closed by rock. */
class NovigenIceCavernsTest {
    private static NovigenBiomeSource source;
    private static final int SEA = 63;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
    }

    @BeforeEach
    void on() {
        novigen.config.NovigenConfig.generateCaves = true;
        novigen.config.NovigenConfig.generateCaveBiomes = true;
        novigen.config.NovigenConfig.generateIceCaverns = true;
    }

    private static String id(Holder<Biome> h) {
        return h == null ? "-" : h.unwrapKey().map(k -> k.location().toString()).orElse("?");
    }

    @Test
    void hallsAreBigDeepAndClosed() {
        long halls = 0, columns = 0, roofTooHigh = 0, openPools = 0, poolCells = 0, wrongBiome = 0, biomeChecks = 0, floorTooLow = 0, warmCentres = 0;
        int maxHeight = 0, maxWidthSeen = 0;
        java.util.Map<String, Integer> wrong = new java.util.TreeMap<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (long seed : new long[] {12345L, -42L, 5807981371709050635L}) {
            source.initForSeed(seed);
            seen.clear();
            for (int gx = -40; gx < 40; gx++) {
                for (int gz = -40; gz < 40; gz++) {
                    NovigenIceCaverns.Hall h = NovigenIceCaverns.hallOf(source, gx, gz);
                    if (h == null) continue;
                    halls++;
                    if (source.iceColdness(h.cx, h.cz) < 0.85f) warmCentres++;
                    if (h.floor < NovigenIceCaverns.LOWEST_FLOOR) floorTooLow++;
                    maxHeight = Math.max(maxHeight, h.height);
                    maxWidthSeen = Math.max(maxWidthSeen, Math.round(2 * Math.max(h.rx, h.rz)));
                    for (int x = h.cx - 70; x <= h.cx + 70; x += 3) {
                        for (int z = h.cz - 70; z <= h.cz + 70; z += 3) {
                            NovigenIceCaverns.Section s = NovigenIceCaverns.sectionAt(source, x, z);
                            if (s == null) continue;
                            columns++;
                            int ground = source.groundAt(x, z);
                            if (s.ceilY > ground - NovigenCaveField.ENTRANCE_DEPTH - 2) roofTooHigh++;
                            if (s.floorY <= s.waterTop) {
                                for (int y = s.floorY; y <= s.waterTop; y++) {
                                    poolCells++;
                                    int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                                    for (int[] o : d) {
                                        NovigenIceCaverns.Section t = NovigenIceCaverns.sectionAt(source, x + o[0], z + o[1]);
                                        int cell = t == null ? NovigenIceCaverns.NONE : t.cell(y);
                                        if (cell == NovigenIceCaverns.AIR) openPools++;
                                    }
                                }
                            }
                            if (((x ^ z) & 15) == 0 && s.u < 0.9f && (x & 3) == 0 && (z & 3) == 0 && s.ceilY - s.floorY >= 6) {
                                biomeChecks++;
                                int y = (s.floorY + s.ceilY) / 2;
                                String b = id(source.getNoiseBiome(x >> 2, y >> 2, z >> 2, null));
                                if (!b.equals("novigen:ice_caves")) { wrongBiome++; wrong.merge(b + " y>>2=" + (y >> 6), 1, Integer::sum); }
                            }
                        }
                    }
                }
            }
        }
        System.out.printf("halls %d, columns %d, max height %d, widest %d, pool cells %d (open %d), roof too high %d, wrong biome %d/%d%n", halls, columns,
                maxHeight, maxWidthSeen, poolCells, openPools, roofTooHigh, wrongBiome, biomeChecks);
        System.out.println(wrong);
        assertTrue(halls > 15, "halls found over 3 seeds: " + halls);
        assertEquals(0, warmCentres);
        assertEquals(0, floorTooLow);
        assertEquals(0, roofTooHigh, "a roof reaches the zone SeedGen reproduces");
        assertTrue(poolCells > 200, "pools: " + poolCells);
        assertTrue(openPools * 200 < poolCells, "pool cells with open air beside them: " + openPools + " of " + poolCells);
        assertEquals(0, wrongBiome, "inside a hall the biome is ice caves");
        assertTrue(maxHeight >= 20 && maxWidthSeen >= 50);
    }

    @Test
    void noLushCavesUnderColdLand() {
        long cold = 0, lush = 0;
        for (long seed : new long[] {12345L, -42L}) {
            source.initForSeed(seed);
            for (int x = -12000; x < 12000; x += 211) {
                for (int z = -12000; z < 12000; z += 223) {
                    int land = source.landKind(source.getBiomeAtBlock(x, z));
                    if (land != NovigenBiomeSource.LAND_SNOWY) continue;
                    for (int y = -40; y <= 40; y += 8) {
                        String b = id(source.caveBiomeAt(x, y, z));
                        cold++;
                        if (b.equals("minecraft:lush_caves")) lush++;
                    }
                }
            }
        }
        System.out.println("cold cave samples " + cold + ", lush " + lush);
        assertTrue(cold > 300);
        assertEquals(0, lush, "lush caves under snowy land");
    }
}
