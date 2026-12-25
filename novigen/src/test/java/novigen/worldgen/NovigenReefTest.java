package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import novigen.config.NovigenConfig;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reefs cover a sensible share of the sea in every colour, their colonies keep to the depth rules, and the corals in them are whole. */
class NovigenReefTest {
    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(registry.asLookup(), true);
    }

    @Test
    void reefShareAndColourVariety() {
        var noise = source.getTerrainNoise();
        int reef = 0, total = 0;
        for (int x = -6000; x <= 6000; x += 24) {
            for (int z = -6000; z <= 6000; z += 24) {
                total++;
                if (NovigenReef.reefStrength(noise, x, z) > 0.0f) reef++;
            }
        }
        float share = reef / (float) total;
        System.out.println("reef share " + share);
        assertTrue(share > 0.15f && share < 0.4f, "reef share " + share);
    }

    @Test
    void noReefsInTheShallowsAndThickestInMidDepths() {
        for (int d = 0; d < NovigenReef.MIN_REEF_DEPTH; d++) assertEquals(0.0f, NovigenReef.depthWeight(d), "reef at depth " + d);
        assertTrue(NovigenReef.depthWeight(NovigenReef.MIN_REEF_DEPTH) > 0.0f);
        for (int d = 12; d <= NovigenReef.REEF_FADE_DEPTH; d++) assertEquals(1.0f, NovigenReef.depthWeight(d), 1e-6f, "depth " + d);
        assertTrue(NovigenReef.depthWeight(38) > 0.0f && NovigenReef.depthWeight(38) < 1.0f);
        assertEquals(0.0f, NovigenReef.depthWeight(NovigenReef.MAX_REEF_DEPTH));
        assertEquals(0.0f, NovigenReef.depthWeight(80));
    }

    private static final int SEA = 63;

    private static NovigenReef.Plan plan(int chunkX, int chunkZ, int depth) {
        return new NovigenReef.Plan(source.getTerrainNoise(), 42L, new ChunkPos(chunkX, chunkZ), (x, z) -> depth, (x, z) -> SEA - depth + 1, SEA);
    }

    /** Colonies stand apart with open sand between them, and nothing in them, rock or coral, has less than 3 blocks of water above. */
    @Test
    void coloniesKeepWaterAboveAndSandBetween() {
        for (int depth : new int[]{7, 8, 9, 10, 12, 16, 24, 34, 41}) {
            int covered = 0, corals = 0, columns = 0, formed = 0, onReef = 0, reef = 0;
            for (int cx = -14; cx < 14; cx++) {
                for (int cz = -14; cz < 14; cz++) {
                    NovigenReef.Plan plan = plan(cx, cz, depth);
                    for (NovigenReef.Big big : plan.corals) {
                        corals++;
                        assertTrue(big.shape().nodes.size() >= 3, big.coral() + " is a stump");
                    }
                    for (long p : plan.taken) assertTrue(BlockPos.getY(p) + NovigenReef.MIN_WATER_ABOVE <= SEA, "depth " + depth + ": coral at y " + BlockPos.getY(p));
                    LongSet under = new LongOpenHashSet();
                    for (ReefFormation f : plan.formations) {
                        for (long p : f.body) {
                            assertTrue(BlockPos.getY(p) + 1 + NovigenReef.MIN_WATER_ABOVE <= SEA, "depth " + depth + ": coral block at y " + BlockPos.getY(p));
                            under.add(ChunkPos.asLong(BlockPos.getX(p), BlockPos.getZ(p)));
                        }
                        for (long p : f.dress.keySet()) {
                            assertTrue(BlockPos.getY(p) + NovigenReef.MIN_WATER_ABOVE <= SEA, "depth " + depth + ": fan at y " + BlockPos.getY(p));
                            assertFalse(plan.taken.contains(p), "a fan in a big coral");
                            assertEquals(null, plan.colonyAt(BlockPos.getX(p), BlockPos.getZ(p)), "a formation in a colony");
                        }
                    }
                    for (int i = 0; i < 256; i++) {
                        int x = cx * 16 + (i & 15), z = cz * 16 + (i >> 4);
                        columns++;
                        boolean strong = NovigenReef.reefStrength(source.getTerrainNoise(), x, z) > 0.8f;
                        if (strong) reef++;
                        if (under.contains(ChunkPos.asLong(x, z))) {
                            formed++;
                            if (strong) onReef++;
                        }
                        if (plan.colonyAt(x, z) == null) continue;
                        covered++;
                        // the top of the rock with a coral on it
                        assertTrue(plan.top(x, z) + NovigenReef.MIN_WATER_ABOVE <= SEA, "depth " + depth + ": rock up to y " + plan.top(x, z));
                    }
                }
            }
            float share = covered / (float) columns;
            float small = formed / (float) columns, close = onReef / (float) reef;
            System.out.printf("depth %d: %.1f%% of the floor in colonies, %d big corals, %.1f%% under formations, %.1f%% on the reefs%n", depth, share * 100, corals, small * 100, close * 100);
            assertTrue(share + small < 0.35f, "no sand left at depth " + depth);
            if (depth >= 12 && depth <= 32) assertTrue(close > 0.14f, "the formations stand too far apart at depth " + depth);
            assertTrue(share < 0.20f, "no sand left at depth " + depth);
            if (depth >= 12 && depth <= 32) assertTrue(share > 0.03f && corals > 100, "no reef at depth " + depth);
        }
    }

    /** Two chunks that see the same colony agree about everything in it, so the order in which they are decorated does not matter. */
    @Test
    void neighbouringChunksAgree() {
        for (int cx = -10; cx < 10; cx++) {
            NovigenReef.Plan a = plan(cx, 3, 16), b = plan(cx + 1, 3, 16);
            int border = cx * 16 + 16;
            for (int z = 48; z < 64; z++) {
                for (int x = border - 1; x <= border; x++) {
                    assertEquals(a.colonyAt(x, z), b.colonyAt(x, z));
                    assertEquals(a.covers(x, z), b.covers(x, z), "column " + x + " " + z);
                    assertEquals(a.top(x, z), b.top(x, z));
                    for (int y = 40; y < SEA; y++) assertEquals(filled(a, BlockPos.asLong(x, y, z)), filled(b, BlockPos.asLong(x, y, z)), "formation at " + x + " " + y + " " + z);
                    for (int y = 40; y < SEA; y++) assertEquals(a.taken.contains(BlockPos.asLong(x, y, z)), b.taken.contains(BlockPos.asLong(x, y, z)));
                }
            }
        }
    }

    /** What a formation puts into a block. */
    private static String filled(NovigenReef.Plan plan, long pos) {
        String found = null;
        for (ReefFormation f : plan.formations) {
            if (!f.fills(pos)) continue;
            assertEquals(null, found, "two formations in one block");
            found = f.body.contains(pos) ? f.theme.name() : f.dress.get(pos).toString();
        }
        return found;
    }

    /** Every formation is one piece that stands on the ground, also on a slope, keeps to its room and reach, and all shapes and colours come up. */
    @Test
    void formationsAreWhole() {
        Map<Object, Integer> seen = new HashMap<>();
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 20_000; i++) {
            int room = ReefFormation.MIN_ROOM + i % 12, slope = i % 5 - 2, wave = i % 3;
            BlockPos foot = new BlockPos(r.nextInt(4000) - 2000, 40, r.nextInt(4000) - 2000);
            IntBinaryOperator ground = (x, z) -> 40 + Math.floorDiv((x - foot.getX()) * slope, 3) + ((z - foot.getZ()) * wave >> 2);
            ReefFormation f = new ReefFormation(r.nextLong(), foot, room, ground);
            seen.merge(f.shape, 1, Integer::sum);
            seen.merge(f.theme, 1, Integer::sum);
            LongOpenHashSet left = new LongOpenHashSet(f.body);
            java.util.ArrayDeque<Long> next = new java.util.ArrayDeque<>();
            for (long p : f.body) {
                assertTrue(BlockPos.getY(p) < 40 + room, f.shape + " outgrows its water");
                if (BlockPos.getY(p) == ground.applyAsInt(BlockPos.getX(p), BlockPos.getZ(p)) && left.remove(p)) next.add(p);
            }
            assertFalse(next.isEmpty(), f.shape + " does not touch the ground");
            while (!next.isEmpty()) {
                long p = next.poll();
                for (Direction d : Direction.values()) if (left.remove(BlockPos.offset(p, d))) next.add(BlockPos.offset(p, d));
            }
            assertTrue(left.isEmpty(), f.shape + " has blocks that hang free");
            f.dress.forEach((p, dressing) -> {
                assertFalse(f.body.contains(p));
                assertTrue(Math.abs(BlockPos.getX(p) - foot.getX()) <= ReefFormation.REACH && Math.abs(BlockPos.getZ(p) - foot.getZ()) <= ReefFormation.REACH, "out of reach");
                boolean held = f.body.contains(BlockPos.offset(p, dressing.facing().getOpposite()));
                assertTrue(held || dressing.facing() == Direction.UP && BlockPos.getY(p) == ground.applyAsInt(BlockPos.getX(p), BlockPos.getZ(p)), "a fan on nothing");
            });
        }
        assertEquals(ReefFormation.Shape.values().length + NovigenReef.Theme.values().length, seen.size(), "never seen: " + seen);
        System.out.println(seen);
    }

    /** Sargassum drifts in mats along the coasts of the milder seas and nowhere else. */
    @Test
    void weedDriftsAlongTheCoast() {
        java.util.Random r = new java.util.Random(3);
        int coast = 0, weed = 0;
        for (int i = 0; i < 400_000 && coast < 3000; i++) {
            int x = r.nextInt(40_000) - 20_000, z = r.nextInt(40_000) - 20_000, depth = SEA - source.heightAt(x, z, SEA);
            float in = weed(x, z);
            if (in > 0.0f) assertTrue(depth >= 2 && depth <= 13, "weed over " + depth + " blocks of water");
            if (depth < 3 || depth > 12 || source.climateAt(x, z)[0] < 0.0 || !NovigenColumns.biomeId(source.getBiomeAtBlock(x, z)).contains("ocean")) continue;
            coast++;
            if (in > 0.0f) weed++;
        }
        float share = weed / (float) coast;
        System.out.printf("sargassum on %.1f%% of the water along the coasts (%d places)%n", share * 100, coast);
        assertTrue(share > 0.01f && share < 0.07f, "sargassum share " + share); // Janne on a quarter of it: "far too much sargassum"
    }

    private static float weed(int x, int z) {
        return NovigenSeaLife.weedAt(source, x, z, SEA);
    }

    /** Every coral is one piece, joined face to face, whose branches only touch the branch they grow from, and fits the water it is given. */
    @Test
    void coralShapesAreWhole() {
        for (CoralShape.Kind kind : CoralShape.Kind.values()) {
            int most = 0;
            for (int i = 0; i < 1500; i++) {
                int room = 3 + i % 10;
                CoralShape shape = CoralShape.at(kind, 7L, new BlockPos(i * 13, 40, i * 7 - 300), room);
                Map<BlockPos, Integer> at = new HashMap<>();
                for (int n = 0; n < shape.nodes.size(); n++) {
                    CoralShape.Node node = shape.nodes.get(n);
                    assertEquals(null, at.put(node.at(), n), "two branches in one block");
                    if (n > 0) {
                        assertTrue(node.parent() < n);
                        assertEquals(node.at(), shape.nodes.get(node.parent()).at().relative(node.from()));
                    }
                }
                int[] thick = shape.thickness(shape.whole());
                for (int n = 0; n < shape.nodes.size(); n++) {
                    CoralShape.Node node = shape.nodes.get(n);
                    assertTrue(node.at().getY() >= 0 && node.at().getY() < room, kind + " outgrows its water");
                    assertTrue(thick[n] >= 1 && thick[n] <= 7);
                    if (n > 0) assertTrue(thick[node.parent()] >= thick[n], kind + " is thicker at the end");
                    for (Direction d : Direction.values()) {
                        Integer other = at.get(node.at().relative(d));
                        assertTrue(other == null || other == node.parent() || shape.nodes.get(other).parent() == n, kind + ": branches side by side");
                    }
                }
                for (BlockPos p : shape.blocks()) assertTrue(p.getY() >= 0 && p.getY() <= room, kind + " outgrows its water");
                shape.plates.forEach((p, held) -> assertTrue(at.containsKey(p.relative(held)) || shape.plates.containsKey(p.relative(held)), "a plate hangs free"));
                most = Math.max(most, shape.nodes.size());
                // the same place always grows the same coral
                assertEquals(shape.nodes, CoralShape.at(kind, 7L, new BlockPos(i * 13, 40, i * 7 - 300), room).nodes);
            }
            assertTrue(most >= 6, kind + " never branches");
        }
    }
}
