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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A tree on a root block with air under it floats, and goes with its root block. Podzol stands in for the root block. */
class TerraFloatingRootTest {
    private static final int SEA = 63;

    private static final TerraDynamicRoots.Kinds KINDS = new TerraDynamicRoots.Kinds() {
        @Override
        public boolean isRooty(BlockState state) {
            return state.is(Blocks.PODZOL);
        }

        @Override
        public boolean isSurfaceRoot(BlockState state) {
            return false;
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
        bindTag(Blocks.OAK_LEAVES, BlockTags.LEAVES);
        bindTag(Blocks.DIRT, BlockTags.DIRT);
        bindTag(Blocks.PODZOL, BlockTags.DIRT);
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
                        case "getHeight", "m_6924_" -> surfaceY((Integer) args[1], (Integer) args[2], (Heightmap.Types) args[0]);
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

        int surfaceY(int x, int z, Heightmap.Types type) {
            int max = 0;
            for (var entry : blocks.entrySet()) {
                long k = entry.getKey();
                if (BlockPos.getX(k) != x || BlockPos.getZ(k) != z) continue;
                BlockState s = entry.getValue();
                if (s.isAir()) continue;
                if (type == Heightmap.Types.OCEAN_FLOOR_WG && s.getCollisionShape(level, BlockPos.of(k)).isEmpty()) continue;
                max = Math.max(max, BlockPos.getY(k) + 1);
            }
            return max;
        }
    }

    private static void tree(MapWorld world, int x, int z) {
        world.set(x, 64, z, Blocks.PODZOL.defaultBlockState());
        for (int y = 65; y <= 69; y++) world.set(x, y, z, Blocks.OAK_LOG.defaultBlockState());
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int y = 68; y <= 70; y++) {
                    if (world.get(x + dx, y, z + dz).isAir()) world.set(x + dx, y, z + dz, Blocks.OAK_LEAVES.defaultBlockState());
                }
            }
        }
    }

    @Test
    void aTreeOnARootBlockOverAirIsRemovedWithItsRootBlock() {
        MapWorld world = new MapWorld();
        for (int x = -8; x <= 23; x++) {
            for (int z = -8; z <= 23; z++) {
                world.set(x, 63, z, Blocks.DIRT.defaultBlockState());
            }
        }
        tree(world, 4, 4);
        world.set(4, 63, 4, Blocks.AIR.defaultBlockState()); // the terrain under it was carved away
        tree(world, 10, 10);

        TerraTreeGuard.sweep(world.level, new ChunkPos(0, 0), SEA, KINDS);

        assertTrue(world.get(4, 64, 4).isAir(), "the root block that holds nothing goes");
        for (int y = 65; y <= 69; y++) assertTrue(world.get(4, y, 4).isAir(), "trunk at y=" + y);
        assertTrue(world.get(4, 69, 5).isAir(), "its crown goes");

        assertEquals(Blocks.PODZOL.defaultBlockState(), world.get(10, 64, 10), "a root block on the ground stays");
        for (int y = 65; y <= 69; y++) assertEquals(Blocks.OAK_LOG.defaultBlockState(), world.get(10, y, 10), "trunk at y=" + y);
        assertFalse(world.get(10, 69, 11).isAir(), "its crown stays");
    }
}
