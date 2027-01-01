package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.config.TerraConfig;

/** The islands of the open sea on the test world: many kinds, apart from every other coast, without steps where their surroundings end, and the same whoever asks. */
class TerraIslandsTest {

    private static final long SEED = 5807981371709050635L;
    private static final int SEA = 63, HALF = 14000;
    private static TerraBiomeSource source;
    private static List<TerraIslands.Site> all;

    @BeforeAll
    static void world() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = newSource();
        all = source.seaIslands().within(0, 0, HALF);
    }

    private static TerraBiomeSource newSource() {
        TerraBiomeSource s = new TerraBiomeSource(ColumnParityTest.moddedBiomes(), true);
        s.initForSeed(SEED);
        return s;
    }

    @Test
    void manyKindsInEverySize() {
        Set<TerraIslands.Outline> outlines = EnumSet.noneOf(TerraIslands.Outline.class);
        Set<TerraIslands.Relief> reliefs = EnumSet.noneOf(TerraIslands.Relief.class);
        Set<String> kinds = new TreeSet<>();
        int giant = 0, great = 0, middle = 0, small = 0;
        for (TerraIslands.Site s : all) {
            outlines.add(s.outline);
            for (TerraIslands.Relief r : s.reliefs) reliefs.add(r);
            kinds.add(s.outline + java.util.Arrays.toString(s.reliefs));
            if (s.radius >= 800.0f) giant++;
            else if (s.radius >= 330.0f) great++;
            else if (s.radius >= 130.0f) middle++;
            else small++;
        }
        System.out.println("ISLANDS " + giant + " giant, " + great + " great, " + middle + " middle, " + small + " small; " + kinds.size() + " kinds");
        assertEquals(TerraIslands.Outline.values().length, outlines.size());
        assertEquals(TerraIslands.Relief.values().length, reliefs.size());
        assertTrue(giant >= 3 && great >= 8 && middle >= 25 && small >= 50, "too few islands");
        assertTrue(kinds.size() >= 40, "the islands repeat themselves");
    }

    /** Open water all round: no island touches a continent, the Arctic, an Acidic Plain or another island. */
    @Test
    void apartFromEveryCoast() {
        for (TerraIslands.Site s : all) {
            for (int k = 0; k < 48; k++) {
                double a = k * Math.PI / 24.0;
                for (float far : new float[] {s.radius * 0.5f, s.radius, s.radius * TerraIslands.EXTENT}) {
                    int x = s.x + (int) Math.round(Math.cos(a) * far), z = s.z + (int) Math.round(Math.sin(a) * far);
                    float coast = TerraTerrain.effectiveCoast(source.getTerrainNoise(), TerraTerrain.continentValue(source.getContinents(), x + TerraConfig.landmassOffsetX, z + TerraConfig.landmassOffsetZ), x, z);
                    assertTrue(coast < -40.0f, "a continent " + -coast + " blocks from " + x + " " + z);
                    assertTrue(source.arcticAt(x, z) == null || !source.isArcticLand(x, z), "Arctic at " + x + " " + z);
                    assertFalse(source.inAcidicPlain(x, z), "Acidic Plain at " + x + " " + z);
                    assertTrue(source.islandAt(x, z) == s, "two islands at " + x + " " + z);
                }
            }
        }
    }

    /** Where the surroundings of an island end it adds nothing any more: the ordinary sea floor, whatever its height, goes on without a step. */
    @Test
    void noStepAtTheRim() {
        for (TerraIslands.Site s : all) {
            for (int k = 0; k < 64; k++) {
                double a = k * Math.PI / 32.0;
                int x = s.x + (int) Math.round(Math.cos(a) * (s.reach - 1.5)), z = s.z + (int) Math.round(Math.sin(a) * (s.reach - 1.5));
                for (float natural = SEA - 70.0f; natural < SEA + 20.0f; natural += 7.0f) {
                    assertEquals(natural, source.seaIslands().height(s, x, z, natural, SEA), 0.01f, "at " + x + " " + z);
                }
            }
        }
    }

    /** The height, the biome and the blocks agree on where the land is, and a second source asked in another order gives the same. */
    @Test
    void landWaterAndBiomesAgree() {
        TerraBiomeSource other = newSource();
        BlockState[] states = new BlockState[384], again = new BlockState[384];
        int land = 0, dryOcean = 0, wetLand = 0, columns = 0;
        Set<String> biomes = new TreeSet<>();
        for (int i = all.size() - 1; i >= 0; i -= 9) {
            TerraIslands.Site s = all.get(i);
            for (int k = 0; k < 400; k++) {
                double a = k * 2.399963, far = s.radius * 1.3 * Math.sqrt(k / 400.0);
                int x = s.x + (int) (Math.cos(a) * far), z = s.z + (int) (Math.sin(a) * far);
                var biome = source.getBiomeAtBlock(x, z);
                int h = source.heightAt(x, z, SEA);
                TerraColumns.buildColumn(source, biome, x, z, -64, 384, SEA, states, null);
                TerraColumns.buildColumn(other, null, x, z, -64, 384, SEA, again, null);
                org.junit.jupiter.api.Assertions.assertArrayEquals(states, again, "column " + x + " " + z);
                columns++;
                boolean ocean = biome.is(BiomeTags.IS_OCEAN) || TerraColumns.biomeId(biome).contains("ocean") || TerraColumns.biomeId(biome).endsWith(":arctic_serene"); // the ice-cold sea
                if (h >= SEA) {
                    land++;
                    biomes.add(TerraColumns.biomeId(biome));
                    if (ocean) dryOcean++;
                    assertFalse(states[SEA + 1 + 64].is(Blocks.WATER), "water over the sea level at " + x + " " + z);
                } else if (!ocean && !TerraColumns.biomeId(biome).contains("river")) {
                    wetLand++;
                }
            }
        }
        System.out.println("ISLANDS land " + land + " of " + columns + ", ocean biome on land " + dryOcean + ", land biome in water " + wetLand + ", biomes " + biomes);
        assertTrue(land > columns / 5);
        assertTrue(dryOcean < land / 50 + 2, "land with an ocean biome: " + dryOcean);
        assertTrue(wetLand < columns / 50, "water with a land biome: " + wetLand);
        assertTrue(biomes.size() > 12, "few biomes: " + biomes);
    }

    /** The CPU computes every area an island reaches, for the GPU kernels do not know it. */
    @Test
    void areasOfIslandsAreKnown() {
        for (TerraIslands.Site s : all) {
            assertTrue(source.ownLandReaches(s.x - 8, s.z - 8, 16, 16));
            int x = s.x + (int) (s.reach * 0.7), z = s.z + (int) (s.reach * 0.7);
            assertTrue(source.ownLandReaches(x - 16, z - 16, 32, 32));
        }
    }

    /** The map of an island is made while a chunk or a far tile waits for it. */
    @Test
    void mapsAreQuick() {
        TerraIslands fresh = newSource().seaIslands();
        List<TerraIslands.Site> sites = fresh.within(0, 0, HALF);
        for (int i = 0; i < 6; i++) fresh.shape(sites.get(sites.size() - 1 - i));
        long most = 0, all = 0;
        for (TerraIslands.Site s : sites) {
            long t = System.nanoTime();
            fresh.shape(s);
            t = System.nanoTime() - t;
            most = Math.max(most, t);
            all += t;
        }
        System.out.println("ISLANDS maps of " + sites.size() + " in " + all / 1000000 + " ms, the slowest " + most / 1000000 + " ms");
        assertTrue(most < 2_000_000_000L, "a map takes " + most / 1000000 + " ms");
    }

    @Test
    void distancesAreTrue() {
        // a disc: the distance to its rim is known everywhere
        int size = 121;
        float[] f = new float[size * size];
        for (int j = 0; j < size; j++) for (int i = 0; i < size; i++) f[j * size + i] = 400.0f - (float) (((i - 60) * (i - 60) + (j - 60) * (j - 60)));
        float[] d = TerraIslandShapes.distances(f, size, TerraIslands.STEP);
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                double real = (20.0 - Math.hypot(i - 60, j - 60)) * TerraIslands.STEP;
                assertEquals(real, d[j * size + i], 0.6, "at " + i + " " + j);
            }
        }
    }
}
