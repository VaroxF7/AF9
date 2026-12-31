package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Root soil and surface roots with no tree must go, those a trunk stands on must stay. Podzol stands in for the root block, rooted dirt for a surface root. */
class TerraDynamicRootsTest {

    private static final TerraDynamicRoots.Kinds KINDS = new TerraDynamicRoots.Kinds() {
        @Override
        public boolean isRooty(BlockState state) {
            return state.is(Blocks.PODZOL);
        }

        @Override
        public boolean isSurfaceRoot(BlockState state) {
            return state.is(Blocks.ROOTED_DIRT);
        }

        @Override
        public BlockState decay(BlockGetter level, BlockPos pos, BlockState rooty) {
            return Blocks.DIRT.defaultBlockState();
        }
    };

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        bindTag(Blocks.OAK_LOG, BlockTags.LOGS);
    }

    @SuppressWarnings("deprecation")
    private static void bindTag(Block block, TagKey<Block> tag) {
        block.builtInRegistryHolder().bindTags(List.of(tag));
    }

    private static final class MapWorld {
        final Map<Long, BlockState> blocks = new HashMap<>();
        final WorldGenLevel level;

        MapWorld() {
            this.level = (WorldGenLevel) Proxy.newProxyInstance(
                    WorldGenLevel.class.getClassLoader(),
                    new Class<?>[]{WorldGenLevel.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getBlockState", "m_8055_" -> get((BlockPos) args[0]);
                        case "setBlock", "m_7731_" -> {
                            blocks.put(((BlockPos) args[0]).asLong(), (BlockState) args[1]);
                            yield true;
                        }
                        case "getHeight", "m_6924_" -> surfaceY((Integer) args[1], (Integer) args[2]);
                        case "getMinBuildHeight", "m_141937_" -> -64;
                        case "getMaxBuildHeight", "m_151558_" -> 320;
                        default -> throw new UnsupportedOperationException(method.getName());
                    }
            );
        }

        BlockState get(BlockPos pos) {
            return blocks.getOrDefault(pos.asLong(), Blocks.AIR.defaultBlockState());
        }

        BlockState get(int x, int y, int z) {
            return get(new BlockPos(x, y, z));
        }

        void set(int x, int y, int z, BlockState state) {
            blocks.put(BlockPos.asLong(x, y, z), state);
        }

        int surfaceY(int x, int z) {
            int max = 0;
            for (var entry : blocks.entrySet()) {
                long k = entry.getKey();
                if (BlockPos.getX(k) != x || BlockPos.getZ(k) != z || entry.getValue().isAir()) continue;
                max = Math.max(max, BlockPos.getY(k) + 1);
            }
            return max;
        }
    }

    @Test
    void sweepsRootsThatHoldNoTreeAndKeepsTheOthers() {
        MapWorld world = new MapWorld();
        for (int x = -8; x <= 23; x++) {
            for (int z = -8; z <= 23; z++) {
                world.set(x, 63, z, Blocks.DIRT.defaultBlockState());
            }
        }
        BlockState root = Blocks.PODZOL.defaultBlockState();
        BlockState surface = Blocks.ROOTED_DIRT.defaultBlockState();

        // the tree is gone: root soil and the roots around it stay behind
        world.set(4, 63, 4, root);
        world.set(4, 64, 5, surface);
        world.set(5, 64, 5, surface);
        // a loose pair of surface roots by itself
        world.set(8, 64, 2, surface);
        world.set(9, 64, 2, surface);

        // a real tree: root, trunk and a surface root touching the trunk
        world.set(10, 63, 10, root);
        world.set(10, 64, 10, Blocks.OAK_LOG.defaultBlockState());
        world.set(11, 64, 10, surface);
        world.set(12, 64, 10, surface);

        TerraDynamicRoots.sweep(world.level, new ChunkPos(0, 0), KINDS);

        assertEquals(Blocks.DIRT.defaultBlockState(), world.get(4, 63, 4), "root soil with no trunk goes back to dirt");
        assertTrue(world.get(4, 64, 5).isAir(), "surface root of the removed tree goes");
        assertTrue(world.get(5, 64, 5).isAir(), "its neighbour goes too");
        assertTrue(world.get(8, 64, 2).isAir(), "a loose surface root goes");
        assertTrue(world.get(9, 64, 2).isAir(), "a loose surface root goes");

        assertEquals(root, world.get(10, 63, 10), "root under a trunk stays");
        assertEquals(surface, world.get(11, 64, 10), "surface root touching a trunk stays");
        assertEquals(surface, world.get(12, 64, 10), "a surface root joined to it stays");
    }

    @Test
    void keepsRootsAtTheEdgeOfTheReadableRegion() {
        MapWorld world = new MapWorld();
        for (int x = -16; x <= 31; x++) {
            for (int z = -16; z <= 31; z++) {
                world.set(x, 63, z, Blocks.DIRT.defaultBlockState());
            }
        }
        BlockState surface = Blocks.ROOTED_DIRT.defaultBlockState();
        // a chain of surface roots that runs to the end of the region (chunk 1 ends at x 31): the trunk may stand in a chunk that is not generated yet
        for (int x = 22; x <= 31; x++) {
            world.set(x, 64, 8, surface);
        }

        TerraDynamicRoots.sweep(world.level, new ChunkPos(0, 0), KINDS);

        for (int x = 22; x <= 31; x++) {
            assertEquals(surface, world.get(x, 64, 8), "surface root at x=" + x + " leads out of the region and stays");
        }
    }
}
