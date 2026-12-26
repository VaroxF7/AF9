package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import novigen.config.NovigenConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Ribben caves ({@link NovigenRibbenCaverns}) and the Acidic Plain above them ({@link NovigenAcidicPlain}): where they lie, how far they reach, that the liquid is held. */
class NovigenRibbenTest {
    private static final int SEA = 63;
    private static final long[] SEEDS = {12345L, -42L, 5807981371709050635L};
    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
    }

    @BeforeEach
    void on() {
        NovigenConfig.generateCaves = true;
        NovigenConfig.generateCaveBiomes = true;
        NovigenConfig.generateRibbenCaves = true;
        NovigenConfig.generateAcidicPlain = true;
    }

    private static String id(Holder<Biome> h) {
        return h.unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    private static String at(int x, int y, int z) {
        return id(source.getNoiseBiome(x >> 2, y >> 2, z >> 2, null));
    }

    /** The middles of the islands of a world, one entry per cell that has one. */
    private static List<int[]> islands(long seed) {
        source.initForSeed(seed);
        List<int[]> found = new ArrayList<>();
        for (int i = -3; i <= 3; i++) {
            for (int j = -3; j <= 3; j++) {
                int[] at = source.nearestAcidicPlain(i * NovigenAcidicPlain.CELL + 1, j * NovigenAcidicPlain.CELL + 1, 0);
                if (at != null) found.add(at);
            }
        }
        return found;
    }

    /** The halls of one island. */
    private static List<NovigenRibbenCaverns.Hall> halls(int[] island) {
        List<NovigenRibbenCaverns.Hall> found = new ArrayList<>();
        int gx = Math.floorDiv(island[0], NovigenRibbenCaverns.CELL), gz = Math.floorDiv(island[1], NovigenRibbenCaverns.CELL);
        for (int i = gx - 4; i <= gx + 4; i++) {
            for (int j = gz - 4; j <= gz + 4; j++) {
                NovigenRibbenCaverns.Hall hall = NovigenRibbenCaverns.hallOf(source, i, j);
                if (hall != null) found.add(hall);
            }
        }
        return found;
    }

    /** Every island has a hall under its middle; no hall reaches out under the sea, into a sulfur cavern, or up into what the far terrain shows. */
    @Test
    void hallsKeepTheirLimits() {
        int islands = 0, halls = 0, columns = 0, wet = 0, spill = 0, sea = 0, sulfur = 0, roofTooThin = 0, tooLow = 0, checks = 0, wrong = 0, open = 0, shards = 0;
        NovigenConfig.generateSulfurCaves = true;
        for (long seed : SEEDS) {
            for (int[] at : islands(seed)) {
                islands++;
                List<NovigenRibbenCaverns.Hall> found = halls(at);
                assertTrue(found.stream().anyMatch(h -> h.x == at[0] && h.z == at[1]), "no hall under the middle of the island at " + at[0] + " " + at[1] + ", seed " + seed);
                for (NovigenRibbenCaverns.Hall hall : found) {
                    halls++;
                    shards += hall.shards.size();
                    int edge = NovigenRibbenCaverns.REACH;
                    for (int d = -edge; d <= edge; d++) { // nothing of a hall may lie where the lookup no longer finds it
                        for (int side = -edge; side <= edge; side += 2 * edge) {
                            if (hall.column(source, hall.x + d, hall.z + side) != null || hall.column(source, hall.x + side, hall.z + d) != null) spill++;
                        }
                    }
                    for (int x = hall.x - edge; x <= hall.x + edge; x += 5) {
                        for (int z = hall.z - edge; z <= hall.z + edge; z += 5) {
                            NovigenRibbenCaverns.Column c = NovigenRibbenCaverns.columnAt(source, x, z);
                            if (c == null || !c.open || c.roof <= c.floor) continue;
                            columns++;
                            if (source.acidicInland(x, z) <= 0.0f) sea++;
                            if (NovigenSulfurCaverns.contains(source, x, c.roof, z)) sulfur++;
                            if (c.wet(c.floor + 1)) wet++;
                            if (c.floor < -89) tooLow++;
                            if (c.roof > source.groundAt(x, z) - NovigenCaveField.ENTRANCE_DEPTH - 2) roofTooThin++;
                            open += c.roof - c.floor;
                            int y = (c.floor + c.roof) / 2;
                            if (c.roof - c.floor < 8) continue;
                            checks++;
                            if (!at(x, y, z).equals("ribben_caves")) wrong++;
                        }
                    }
                }
            }
        }
        System.out.printf("RIBBEN %d halls under %d islands: %d columns, %d with liquid, mean height %.1f, %d shards; under the sea %d, in a sulfur cavern %d, roof too thin %d, too low %d, cut off %d, wrong biome %d of %d%n",
                halls, islands, columns, wet, open / (double) columns, shards, sea, sulfur, roofTooThin, tooLow, spill, wrong, checks);
        assertTrue(islands > 10, "islands over 3 seeds: " + islands);
        assertEquals(0, sea, "columns of a hall under the sea");
        assertEquals(0, sulfur, "columns of a hall that open into a sulfur cavern");
        assertEquals(0, spill, "columns of a hall outside its reach");
        assertEquals(0, tooLow);
        assertEquals(0, roofTooThin, "a hall reaches the zone the far terrain shows");
        assertTrue(wrong * 50 <= checks, "hall outside its biome: " + wrong + " of " + checks);
        assertTrue(wet * 100 > columns * 25 && wet * 100 < columns * 75, "lakes and shores both: " + wet + " of " + columns);
    }

    /** What a hall's column says must not depend on what was asked before it, or neighbour chunks would disagree. */
    @Test
    void aColumnIsTheSameInAnyOrder() {
        source.initForSeed(SEEDS[2]);
        int[] seen = new int[161 * 161];
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < seen.length; i++) {
                int k = round == 0 ? i : (int) ((i * 7919L) % seen.length), x = -400 + (k % 161) * 5, z = -400 + (k / 161) * 5;
                NovigenRibbenCaverns.Column c = NovigenRibbenCaverns.columnAt(source, x, z);
                int value = c == null ? 0 : 31 * (31 * c.floor + c.roof) + c.hall.lake + (c.open ? 100_000 : 200_000);
                if (round == 0) seen[k] = value;
                else assertEquals(seen[k], value, "column " + x + " " + z);
            }
        }
    }

    /** Janne 2026-12-26: Ribben caves only below the island. None anywhere else in the world, none under the sea beside it, none near the surface. */
    @Test
    void theBiomeLiesOnlyUnderTheIsland() {
        int ribben = 0;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int x = -12000; x < 12000; x += 487) {
                for (int z = -12000; z < 12000; z += 491) {
                    for (int y = -92; y <= 20; y += 8) if (at(x, y, z).equals("ribben_caves")) assertUnderTheIsland(x, y, z);
                }
            }
            int[] middle = source.nearestAcidicPlain(0, 0, 3);
            if (middle == null) continue;
            for (int x = middle[0] - 600; x <= middle[0] + 600; x += 12) {
                for (int z = middle[1] - 600; z <= middle[1] + 600; z += 12) {
                    for (int y = -92; y <= 20; y += 8) {
                        if (!at(x, y, z).equals("ribben_caves")) continue;
                        ribben++;
                        assertUnderTheIsland(x, y, z);
                    }
                }
            }
        }
        assertTrue(ribben > 1000, "hardly any Ribben caves under the islands: " + ribben);
    }

    private static void assertUnderTheIsland(int x, int y, int z) {
        int bx = x >> 2 << 2, bz = z >> 2 << 2; // the biome of a cell of four blocks is that of its first one
        assertEquals("acidic_plain", id(source.getBiomeAtBlock(bx, bz)), "the land over Ribben caves at " + x + " " + y + " " + z);
        assertTrue(source.acidicInland(bx, bz) > 0.0f, "Ribben caves under the sea at " + x + " " + y + " " + z);
        assertTrue(y <= 0, "Ribben caves at y " + y);
    }

    private static int[] island() {
        source.initForSeed(SEEDS[2]);
        int[] at = source.nearestAcidicPlain(0, 0, 3);
        assertNotNull(at, "no Acidic Plain within three cells of spawn");
        return at;
    }

    @Test
    void everyWorldHasAnIslandButNotAtSpawn() {
        int found = 0;
        double nearest = Double.MAX_VALUE, farthest = 0.0;
        StringBuilder radii = new StringBuilder();
        for (long seed = 1; seed <= 12; seed++) {
            source.initForSeed(seed);
            int[] at = source.nearestAcidicPlain(0, 0, 3);
            if (at == null) continue;
            found++;
            radii.append(' ').append(Math.round(source.acidicAt(at[0], at[1]).radius));
            double d = Math.hypot(at[0], at[1]);
            nearest = Math.min(nearest, d);
            farthest = Math.max(farthest, d);
        }
        System.out.printf("ACIDIC PLAIN nearest island on 12 seeds: found on %d, %.0f to %.0f blocks from spawn, radii%s%n", found, nearest, farthest, radii);
        assertTrue(found >= 11, "only " + found + " of 12 worlds have an island within three cells");
        assertTrue(nearest > 800.0, "an island lies at the spawn: " + nearest);
    }

    /** One island and the sea round it: all by itself, red rivers that reach the sea, pale rock, and a sea that turns back to ordinary water in steps. */
    @Test
    void theIslandStandsAloneAndFadesIntoTheSea() {
        int[] at = island();
        int land = 0, river = 0, rock = 0, mouth = 0, highest = 0, plain = 0, shallows = 0, drift = 0, jumps = 0;
        double other = 1000.0;
        int step = 4, wide = 1000 / step + 1;
        String[] biomes = new String[wide * wide];
        for (int i = 0; i < wide; i++) {
            for (int j = 0; j < wide; j++) {
                int x = at[0] - 500 + i * step, z = at[1] - 500 + j * step;
                NovigenAcidicPlain.Site site = source.acidicAt(x, z);
                String b = biomes[i * wide + j] = id(source.getBiomeAtBlock(x, z));
                int h = source.heightAt(x, z, SEA);
                assertNotNull(site, "the island's surroundings end too early at " + x + " " + z);
                NovigenAcidicPlain.Ground g = source.acidicGround(site, x, z);
                boolean own = g.inland > 0.0f;
                if (own) {
                    assertEquals("acidic_plain", b, "biome on the island at " + x + " " + z);
                    land++;
                    if (g.liquid) river++;
                    if (g.rock > 0.5f) rock++;
                    highest = Math.max(highest, h - SEA);
                } else {
                    if (h >= SEA) other = Math.min(other, Math.hypot(x - at[0], z - at[1]));
                    if (g.liquid) mouth++;
                }
                if (!own && b.equals("acidic_plain")) plain++;
                if (b.equals("acidic_shallows_ocean")) shallows++;
                if (b.equals("acidic_drift_ocean")) drift++;
            }
        }
        for (int i = 1; i < wide; i++) { // from the red water to the open ocean only over the steps between
            for (int j = 1; j < wide; j++) {
                String a = biomes[i * wide + j];
                for (String b : new String[] {biomes[(i - 1) * wide + j], biomes[i * wide + j - 1]}) {
                    if (!a.equals(b) && (a.equals("acidic_plain") || b.equals("acidic_plain")) && !(a + b).contains("shallows")) jumps++;
                }
            }
        }
        System.out.printf("ACIDIC PLAIN %d m2 of land, rivers %.1f%%, rock %.1f%%, highest %d; red sea %d, shallows %d, drift %d cells, liquid outside the shore %d, jumps %d%n", land * step * step,
                100.0 * river / land, 100.0 * rock / land, highest, plain, shallows, drift, mouth, jumps);
        System.out.printf("ACIDIC PLAIN nearest other land %.0f blocks from the middle%n", other);
        assertTrue(land * step * step > 90_000, "the island is small");
        assertTrue(river * 100 > land * 2 && river * 100 < land * 20, "rivers " + river + " of " + land);
        assertTrue(rock * 100 > land * 2, "pale rock " + rock + " of " + land);
        assertTrue(highest > 25 && highest < 110, "highest ground " + highest);
        // a small island has less red water round it than a big one
        assertTrue(plain * 100 > land && shallows > 200 && drift > 200, "the red fades in steps: " + plain + " of " + land);
        assertTrue(jumps * 20 < plain, "red water right beside the open ocean: " + jumps);
    }

    /** All caves deep under the island belong to the Ribben caves. */
    @Test
    void ribbenCavesLieUnderTheIsland() {
        int[] at = island();
        int red = 0, all = 0;
        for (int dx = -120; dx <= 120; dx += 24) {
            for (int dz = -120; dz <= 120; dz += 24) {
                for (int y = -84; y <= -36; y += 8) {
                    all++;
                    if (at(at[0] + dx, y, at[1] + dz).equals("ribben_caves")) red++;
                }
            }
        }
        assertTrue(red * 100 > all * 85, "Ribben caves under the island: " + red + " of " + all);
    }

    @Test
    void theSwitchesWork() {
        int[] at = island();
        NovigenConfig.generateRibbenCaves = false;
        NovigenConfig.generateAcidicPlain = false;
        source.initForSeed(1L);
        source.initForSeed(SEEDS[2]);
        assertTrue(source.nearestAcidicPlain(0, 0, 3) == null, "an island with the switch off");
        assertTrue(!at(at[0], -60, at[1]).equals("ribben_caves"), "Ribben caves with the switch off");
        NovigenConfig.generateRibbenCaves = true;
        NovigenConfig.generateAcidicPlain = true;
        source.initForSeed(1L);
        source.initForSeed(SEEDS[2]);
        assertNotNull(source.nearestAcidicPlain(0, 0, 3));
    }

    /** GregTech looks up the fluids of its recipes by the tag forge:<name>: without it the recipe for Ribben Lites takes nothing. */
    @Test
    void theLiquidHasTheTagGregTechAsksFor() throws java.io.IOException {
        try (var in = NovigenRibbenTest.class.getResourceAsStream("/data/forge/tags/fluids/ribben_lites.json")) {
            assertNotNull(in, "no tag forge:ribben_lites");
            assertTrue(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).contains("\"novigen:ribben_lites\""), "the tag does not hold the liquid");
        }
    }
}
