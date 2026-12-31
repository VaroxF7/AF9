package com.ashfall.terrain.worldgen;

import java.lang.reflect.Proxy;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.SmallDripleafBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import com.ashfall.terrain.util.OpenSimplexNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Vines and dripleaves in a hall of cave air, 14 high, with a moss floor and a pool in it that has clay (lush) or rock (vibrant) under it. */
class TerraLushLifeTest {
    private static final int FLOOR = 0, ROOF = 14, SIZE = 32;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    private static final class Hall {
        final Map<Long, BlockState> blocks = new HashMap<>();
        final WorldGenLevel level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState", "m_8055_" -> get((BlockPos) args[0]);
                    case "setBlock", "m_7731_" -> {
                        this.blocks.put(((BlockPos) args[0]).asLong(), (BlockState) args[1]);
                        yield true;
                    }
                    case "getMinBuildHeight", "m_141937_" -> -16;
                    case "getMaxBuildHeight", "m_151558_" -> 32;
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> throw new UnsupportedOperationException(method.getName());
                });

        Hall(boolean clayBed) {
            for (int x = 0; x < SIZE; x++) {
                for (int z = 0; z < SIZE; z++) {
                    boolean pool = x > 6 && x < 24 && z > 6 && z < 24;
                    if (pool && clayBed) this.blocks.put(BlockPos.asLong(x, FLOOR - 2, z), Blocks.CLAY.defaultBlockState());
                    this.blocks.put(BlockPos.asLong(x, FLOOR - 1, z), (pool ? Blocks.WATER : Blocks.MOSS_BLOCK).defaultBlockState());
                    for (int y = FLOOR; y < ROOF; y++) this.blocks.put(BlockPos.asLong(x, y, z), Blocks.CAVE_AIR.defaultBlockState());
                }
            }
        }

        BlockState get(BlockPos pos) {
            return this.blocks.getOrDefault(pos.asLong(), Blocks.STONE.defaultBlockState());
        }

        int count(net.minecraft.world.level.block.Block block) {
            return (int) this.blocks.values().stream().filter(s -> s.is(block)).count();
        }

        Hall grow(long seed, int kind, int... chunks) {
            BitSet green = new BitSet();
            green.set(0, 3);
            for (int c : chunks) new TerraLushLife(this.level, null, new OpenSimplexNoise(seed), seed, (x, y, z) -> kind).run(new ChunkPos(c & 1, c >> 1), green);
            return this;
        }
    }

    /** Every plant hangs or stands on what the game lets it stand on, whole, and leaves room under or over itself. */
    private static void check(Hall hall) {
        hall.blocks.forEach((key, s) -> {
            BlockPos p = BlockPos.of(key);
            BlockState above = hall.get(p.above()), below = hall.get(p.below());
            if (s.is(Blocks.CAVE_VINES) || s.is(Blocks.CAVE_VINES_PLANT)) {
                assertTrue(above.is(Blocks.CAVE_VINES_PLANT) || above.is(Blocks.STONE), "vine under " + above);
                assertEquals(s.is(Blocks.CAVE_VINES), !below.is(Blocks.CAVE_VINES) && !below.is(Blocks.CAVE_VINES_PLANT), "only the last block is a tip");
                if (s.is(Blocks.CAVE_VINES)) assertTrue(below.isAir() && hall.get(p.below(TerraLushLife.GAP)).isAir(), "room under the curtain at " + p);
            } else if (s.is(Blocks.BIG_DRIPLEAF) || s.is(Blocks.BIG_DRIPLEAF_STEM)) {
                assertTrue(below.is(Blocks.BIG_DRIPLEAF_STEM) || below.is(Blocks.CLAY) || below.is(Blocks.MOSS_BLOCK), "big dripleaf on " + below + " at " + p);
                if (s.is(Blocks.BIG_DRIPLEAF)) assertTrue(above.isAir(), "leaf under " + above);
                else assertTrue(above.is(Blocks.BIG_DRIPLEAF) || above.is(Blocks.BIG_DRIPLEAF_STEM), "stem under " + above);
                if (s.is(Blocks.BIG_DRIPLEAF_STEM)) assertEquals(p.getY() < FLOOR, s.getValue(BlockStateProperties.WATERLOGGED));
            } else if (s.is(Blocks.SMALL_DRIPLEAF)) {
                boolean lower = s.getValue(SmallDripleafBlock.HALF) == DoubleBlockHalf.LOWER;
                assertTrue((lower ? above : below).is(Blocks.SMALL_DRIPLEAF), "half a small dripleaf at " + p);
                if (lower) assertTrue(below.is(Blocks.CLAY) || below.is(Blocks.MOSS_BLOCK), "small dripleaf on " + below);
                assertEquals(p.getY() < FLOOR, s.getValue(BlockStateProperties.WATERLOGGED));
            } else if (s.is(Blocks.WATER)) {
                for (Direction d : Direction.Plane.HORIZONTAL) assertTrue(!hall.get(p.relative(d)).isAir(), "the pool stays held");
            }
        });
    }

    @Test
    void lushCavesAreFullOfThemAndVibrantCavernsHaveSome() {
        int[][] found = new int[3][4];
        for (int kind : new int[] {TerraLushLife.LUSH, TerraLushLife.VIBRANT}) {
            for (long seed = 1; seed <= 30; seed++) {
                Hall hall = new Hall(kind == TerraLushLife.LUSH).grow(seed, kind, 0, 1, 2, 3);
                check(hall);
                found[kind][0] += hall.count(Blocks.CAVE_VINES);
                found[kind][1] += hall.count(Blocks.BIG_DRIPLEAF);
                found[kind][2] += hall.count(Blocks.SMALL_DRIPLEAF) / 2;
                found[kind][3] += (int) hall.blocks.values().stream().filter(s -> s.hasProperty(CaveVines.BERRIES) && s.getValue(CaveVines.BERRIES)).count();
            }
        }
        float columns = 30f * SIZE * SIZE;
        for (int[] f : found) System.out.printf("vines %.3f big %.3f small %.3f berries %.3f per column%n", f[0] / columns, f[1] / columns, f[2] / columns, f[3] / columns);
        int[] lush = found[TerraLushLife.LUSH], vibrant = found[TerraLushLife.VIBRANT];
        assertTrue(lush[0] / columns > 0.15f && lush[0] / columns < 0.35f, "curtains in groups under the lush roofs");
        for (int i = 0; i < 4; i++) assertTrue(vibrant[i] > 0 && vibrant[i] * 2 < lush[i], "some in the vibrant caverns, far fewer than in the lush caves: " + i);
        assertTrue(lush[1] / columns > 0.01f && lush[2] / columns > 0.01f, "dripleaves");
    }

    @Test
    void chunkOrderDoesNotMatter() {
        for (int kind : new int[] {TerraLushLife.LUSH, TerraLushLife.VIBRANT}) {
            assertEquals(new Hall(true).grow(7, kind, 0, 1, 2, 3).blocks, new Hall(true).grow(7, kind, 3, 1, 0, 2).blocks);
        }
    }

    @Test
    void otherCavesStayAsTheyAre() {
        assertEquals(new Hall(true).blocks, new Hall(true).grow(7, TerraLushLife.NONE, 0, 1, 2, 3).blocks);
    }
}
