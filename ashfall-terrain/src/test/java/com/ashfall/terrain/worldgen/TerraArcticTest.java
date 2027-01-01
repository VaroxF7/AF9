package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import com.ashfall.terrain.config.TerraConfig;

/** The Arctic ({@link TerraArctic}): rare, large, in the coldest sea, with no other land around it and no seam where its map ends. */
class TerraArcticTest {

    private static final int SEA = 63;
    private static final long SEED = 5807981371709050635L;
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes(), true);
        source.initForSeed(SEED);
    }

    private static String id(Holder<Biome> b) {
        return b.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
    }

    private static int[] site() {
        int[] at = source.nearestArctic(0, 0, 4);
        assertNotNull(at, "no landmass of the Arctic within four cells of spawn");
        return at;
    }

    @Test
    void oneIsWithinReachButNotAtSpawn() {
        int found = 0;
        double nearest = Double.MAX_VALUE, farthest = 0.0;
        for (long seed = 1; seed <= 12; seed++) {
            source.initForSeed(seed);
            int[] at = source.nearestArctic(0, 0, 4);
            if (at == null) continue;
            found++;
            double d = Math.hypot(at[0], at[1]);
            nearest = Math.min(nearest, d);
            farthest = Math.max(farthest, d);
        }
        source.initForSeed(SEED);
        System.out.printf("ARCTIC nearest landmass on 12 seeds: found on %d, %.0f to %.0f blocks from spawn%n", found, nearest, farthest);
        assertTrue(found >= 11, "only " + found + " of 12 worlds have the Arctic within four cells");
        assertTrue(nearest > 5_000.0, "the Arctic lies at the spawn: " + nearest);
    }

    @Test
    void itIsLargeAndHasItsOwnBiomesOnly() {
        int[] at = site();
        int land = 0, ice = 0, tundra = 0, serene = 0, other = 0, breakaway = 0, highest = 0;
        double breakawayFrom = 1e9;
        String strange = "";
        for (int dx = -3600; dx <= 3600; dx += 40) {
            for (int dz = -3600; dz <= 3600; dz += 40) {
                int x = at[0] + dx, z = at[1] + dz;
                if (Math.hypot(dx, dz) > 3600.0) continue;
                String biome = id(source.getBiomeAtBlock(x, z));
                int h = source.heightAt(x, z, SEA);
                boolean isLand = source.isArcticLand(x, z);
                if (isLand) land++;
                highest = Math.max(highest, h - SEA);
                switch (biome) {
                    case "ashfall_terrain:the_arctic" -> ice++;
                    case "ashfall_terrain:arctic_tundra" -> tundra++;
                    case "ashfall_terrain:arctic_serene" -> serene++;
                    case "ashfall_terrain:breakaway_ocean" -> { // the sea around it: the pack ice breaks up where the climate gets warmer
                        breakaway++;
                        breakawayFrom = Math.min(breakawayFrom, Math.hypot(dx, dz));
                    }
                    default -> {
                        other++;
                        strange = biome + " at " + x + "," + z;
                    }
                }
                assertEquals(isLand, biome.equals("ashfall_terrain:the_arctic") || biome.equals("ashfall_terrain:arctic_tundra"), "biome and ground disagree at " + x + "," + z + ": " + biome);
                assertTrue(isLand ? h >= SEA - 1 : h < SEA, "height " + h + " at " + x + "," + z + " in " + biome);
            }
        }
        System.out.printf("ARCTIC land %.1f million blocks, ice country %d, tundra %d, sea %d, highest %d%n", land * 1600 / 1e6, ice, tundra, serene, highest);
        System.out.println("ARCTIC breakaway ocean " + breakaway + ", from " + (int) breakawayFrom + " blocks");
        assertEquals(0, other, "a biome that does not belong here: " + strange);
        assertTrue(breakaway * 100 < serene && breakawayFrom > 3000.0, "breakaway ocean " + breakaway + " from " + breakawayFrom);
        assertTrue(land * 1600L > 6_000_000L, "the landmass is small: " + land * 1600L);
        assertTrue(ice > tundra && tundra * 15 > ice, "ice " + ice + " and tundra " + tundra);
        assertTrue(highest > 70 && highest < 130, "highest ground " + highest);
    }

    /** As in the reference picture: low round domes under snow, bare ice only here and there, rock on the flanks, no cliffs of ice. */
    @Test
    void itLooksLikeTheReference() {
        int[] at = site();
        int land = 0, snow = 0, ice = 0, steepIce = 0;
        int[] heights = new int[400];
        net.minecraft.world.level.block.state.BlockState[] states = new net.minecraft.world.level.block.state.BlockState[608];
        for (int dx = -3000; dx <= 3000; dx += 47) {
            for (int dz = -3000; dz <= 3000; dz += 47) {
                int x = at[0] + dx, z = at[1] + dz;
                if (!source.isArcticLand(x, z)) continue;
                int top = TerraColumns.buildColumn(source, null, x, z, -96, 608, SEA, states, null);
                net.minecraft.world.level.block.state.BlockState ground = states[top + 96];
                land++;
                heights[Math.max(0, top - SEA)]++;
                boolean white = ground.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK);
                if (white) snow++;
                if (ground.is(net.minecraft.tags.BlockTags.ICE) || ground.is(net.minecraft.world.level.block.Blocks.PACKED_ICE) || ground.is(net.minecraft.world.level.block.Blocks.BLUE_ICE)) {
                    ice++;
                    if (TerraColumns.broadGradient(source, x, z, SEA) > 1.0f) steepIce++;
                }
            }
        }
        int middle = 0;
        for (int sum = 0; sum < land / 2; middle++) sum += heights[middle];
        System.out.printf("ARCTIC cover: snow %.0f %%, bare ice %.0f %%, ice on steep ground %.1f %%, half of the land under %d blocks%n", 100.0 * snow / land, 100.0 * ice / land,
                100.0 * steepIce / land, middle);
        assertTrue(snow > land * 0.5, "too little snow: " + snow + " of " + land);
        assertTrue(ice > land * 0.03 && ice < land * 0.20, "bare ice: " + ice + " of " + land);
        assertTrue(steepIce < land * 0.03, "walls of ice: " + steepIce + " of " + land);
        assertTrue(middle > 30 && middle < 70, "half of the land lies under " + middle);
    }

    /** Lines from its middle out into the ordinary world: the ground never jumps, wherever one rule hands over to the next. */
    @Test
    void theWorldGoesOnWithoutASeam() {
        int[] at = site();
        Random r = new Random(3);
        int columns = 0, jumps = 0, cliffs = 0;
        String worst = "";
        float most = 0.0f;
        for (int k = 0; k < 24; k++) {
            double angle = Math.PI * 2.0 * (k + r.nextDouble()) / 24.0;
            float last = Float.NaN;
            for (int d = 3000; d < 6600; d++) {
                int x = at[0] + (int) Math.round(Math.cos(angle) * d), z = at[1] + (int) Math.round(Math.sin(angle) * d);
                float h = source.heightFAt(x, z, SEA);
                assertTrue(h > -90.0f && h < 460.0f, "height " + h + " at " + x + "," + z);
                float step = Math.abs(h - last);
                if (step > 9.0f) {
                    if (Math.max(h, last) < SEA - 8) cliffs++; // the cliffs of the sea floors around (TerraOcean)
                    else jumps++; // sea stacks and the flanks of small islands
                }
                if (d <= TerraArctic.LAND_RADIUS && step > most) {
                    most = step;
                    worst = x + "," + z + " at distance " + d;
                }
                last = h;
                columns++;
            }
        }
        System.out.println("ARCTIC border columns " + columns + ", steps over 9 blocks " + jumps + ", cliffs under water " + cliffs + ", largest on the landmass " + most + " (" + worst + ")");
        assertTrue(jumps <= columns / 1500, jumps + " jumps in " + columns + " columns");
        assertTrue(cliffs <= columns / 1000, cliffs + " cliffs under water in " + columns + " columns");
        assertTrue(most < 16.0f, "a wall of " + most + " blocks at " + worst);
    }

    /** What the GPU leaves to the CPU must be every area in which any column belongs to the Arctic. */
    @Test
    void reachesKnowsEveryColumn() {
        int[] at = site();
        Random r = new Random(12);
        int inside = 0;
        for (int k = 0; k < 4000; k++) {
            int x0 = at[0] + r.nextInt(16_000) - 8_000, z0 = at[1] + r.nextInt(16_000) - 8_000;
            boolean any = false;
            for (int i = 0; i < 64; i++) any |= source.arcticAt(x0 + r.nextInt(256), z0 + r.nextInt(256)) != null;
            if (any) {
                inside++;
                assertTrue(source.ownLandReaches(x0, z0, 256, 256), "the area at " + x0 + "," + z0 + " would go to the GPU");
            }
        }
        assertTrue(inside > 500);
    }
}
