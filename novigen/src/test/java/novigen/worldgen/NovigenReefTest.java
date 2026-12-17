package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import novigen.config.NovigenConfig;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reef patches cover a sensible share of the sea and every coral colour is dominant somewhere. */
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
        boolean[] seen = new boolean[5];
        for (int x = -6000; x <= 6000; x += 24) {
            for (int z = -6000; z <= 6000; z += 24) {
                total++;
                if (NovigenReef.reefStrength(noise, x, z) > 0.0f) reef++;
                int d = NovigenReef.dominant(noise, x, z, 1);
                assertTrue(d >= 0 && d < 5);
                seen[d] = true;
            }
        }
        float share = reef / (float) total;
        System.out.println("reef share " + share);
        assertTrue(share > 0.25f && share < 0.8f, "reef share " + share);
        for (boolean s : seen) assertTrue(s, "a coral colour is never dominant");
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

    /** A flat sea: sand up to {@code floor - 1}, water from {@code floor} up to sea level (as Novigen fills it), air above. */
    private static WorldGenLevel sea(int floor, Map<BlockPos, BlockState> placed) {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, (proxy, m, args) -> {
            Class<?>[] t = m.getParameterTypes();
            Class<?> r = m.getReturnType();
            if (t.length == 1 && t[0] == BlockPos.class && r == BlockState.class) return state(floor, placed, (BlockPos) args[0]);
            if (t.length == 1 && t[0] == BlockPos.class && r.getSimpleName().equals("FluidState")) return state(floor, placed, (BlockPos) args[0]).getFluidState();
            if (t.length == 1 && t[0] == BlockPos.class && r == boolean.class) return true; // ensureCanWrite / hasChunkAt
            if (t.length >= 3 && t[0] == BlockPos.class && t[1] == BlockState.class && r == boolean.class) {
                placed.put(((BlockPos) args[0]).immutable(), (BlockState) args[1]);
                return true;
            }
            if (t.length == 3 && t[0] == Heightmap.Types.class) return floor;
            throw new UnsupportedOperationException(m.getName());
        });
    }

    private static BlockState state(int floor, Map<BlockPos, BlockState> placed, BlockPos p) {
        BlockState s = placed.get(p);
        if (s != null) return s;
        if (p.getY() < floor) return Blocks.SAND.defaultBlockState();
        return p.getY() <= SEA ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** Every reef structure, at every depth, keeps 3 blocks of water above all its blocks; coral tree trunks stay joined face to face. */
    @Test
    void reefStructuresNeverReachTheSurface() {
        var coral = NovigenReef.corals()[0];
        for (int depth = NovigenReef.MIN_REEF_DEPTH; depth <= 30; depth++) {
            int floor = SEA - depth + 1;
            for (int seed = 0; seed < 40; seed++) {
                for (int kind = 0; kind < 3; kind++) {
                    Map<BlockPos, BlockState> placed = new HashMap<>();
                    WorldGenLevel level = sea(floor, placed);
                    RandomSource rand = RandomSource.create(seed * 31L + depth * 7L + kind);
                    BlockPos base = new BlockPos(0, floor, 0);
                    int room = depth - NovigenReef.MIN_WATER_ABOVE - rand.nextInt(5);
                    switch (kind) {
                        case 0 -> { if (room >= 7) NovigenReef.coralTree(level, base, coral, coral, Math.min(room - 3, 10), rand); }
                        case 1 -> { if (room >= 4) NovigenReef.tableCoral(level, base, coral, room, rand); }
                        default -> { if (room >= 3) NovigenReef.brainDome(level, base, coral, room, rand); }
                    }
                    for (var e : placed.entrySet()) {
                        int top = e.getKey().getY();
                        assertTrue(top + NovigenReef.MIN_WATER_ABOVE <= SEA,
                                "kind " + kind + " depth " + depth + ": block at y " + top + " has only " + (SEA - top) + " water above");
                    }
                    if (kind == 0) assertTrunkJoined(placed, coral.block(), base);
                }
            }
        }
    }

    /** All coral blocks of a tree are reachable from its foot through shared faces. */
    private static void assertTrunkJoined(Map<BlockPos, BlockState> placed, net.minecraft.world.level.block.Block block, BlockPos base) {
        Set<BlockPos> blocks = new HashSet<>();
        placed.forEach((p, s) -> { if (s.is(block)) blocks.add(p); });
        if (blocks.isEmpty()) return;
        assertTrue(blocks.contains(base), "tree has no foot");
        Set<BlockPos> seen = new HashSet<>();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        todo.add(base);
        seen.add(base);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (blocks.contains(n) && seen.add(n)) todo.add(n);
            }
        }
        assertEquals(blocks.size(), seen.size(), "coral tree has blocks only joined by an edge");
    }
}
