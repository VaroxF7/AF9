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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        Set<NovigenReef.Theme> seen = java.util.EnumSet.noneOf(NovigenReef.Theme.class);
        for (int x = -6000; x <= 6000; x += 24) {
            for (int z = -6000; z <= 6000; z += 24) {
                total++;
                if (NovigenReef.reefStrength(noise, x, z) > 0.0f) reef++;
                seen.add(NovigenReef.dominant(noise, x, z));
            }
        }
        float share = reef / (float) total;
        System.out.println("reef share " + share);
        assertTrue(share > 0.25f && share < 0.8f, "reef share " + share);
        assertEquals(NovigenReef.Theme.values().length, seen.size(), "a coral colour is never dominant: " + seen);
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
            int covered = 0, corals = 0, columns = 0;
            for (int cx = -14; cx < 14; cx++) {
                for (int cz = -14; cz < 14; cz++) {
                    NovigenReef.Plan plan = plan(cx, cz, depth);
                    for (NovigenReef.Big big : plan.corals) {
                        corals++;
                        assertTrue(big.shape().nodes.size() >= 3, big.coral() + " is a stump");
                    }
                    for (long p : plan.taken) assertTrue(BlockPos.getY(p) + NovigenReef.MIN_WATER_ABOVE <= SEA, "depth " + depth + ": coral at y " + BlockPos.getY(p));
                    for (int i = 0; i < 256; i++) {
                        int x = cx * 16 + (i & 15), z = cz * 16 + (i >> 4);
                        columns++;
                        if (plan.colonyAt(x, z) == null) continue;
                        covered++;
                        // the top of the rock with a coral on it
                        assertTrue(plan.top(x, z) + NovigenReef.MIN_WATER_ABOVE <= SEA, "depth " + depth + ": rock up to y " + plan.top(x, z));
                    }
                }
            }
            float share = covered / (float) columns;
            System.out.printf("depth %d: %.1f%% of the floor in colonies, %d big corals%n", depth, share * 100.0f, corals);
            assertTrue(share < 0.35f, "no sand left at depth " + depth);
            if (depth >= 12 && depth <= 32) assertTrue(share > 0.05f && corals > 100, "no reef at depth " + depth);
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
                    for (int y = 40; y < SEA; y++) assertEquals(a.taken.contains(BlockPos.asLong(x, y, z)), b.taken.contains(BlockPos.asLong(x, y, z)));
                }
            }
        }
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
