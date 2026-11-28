package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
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

/**
 * Verifies that removing an invalid tree preserves neighboring healthy canopies, clears orphaned bee nests,
 * and drops floating hanging vines while keeping supported vines intact.
 */
class NovigenTreeGuardAndVineSweepTest {
    private static final int SEA = 63;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        bindTag(Blocks.OAK_LOG, BlockTags.LOGS);
        bindTag(Blocks.OAK_LEAVES, BlockTags.LEAVES);
        bindTag(Blocks.DIRT, BlockTags.DIRT);
        bindTag(Blocks.GRASS_BLOCK, BlockTags.DIRT);
        bindTag(Blocks.STONE, BlockTags.BASE_STONE_OVERWORLD);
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

    @Test
    void removingBadTreePreservesAdjacentHealthyCanopyAndClearsOrphanNest() {
        MapWorld world = new MapWorld();
        for (int x = -8; x <= 23; x++) {
            for (int z = -8; z <= 23; z++) {
                world.set(x, 64, z, Blocks.DIRT.defaultBlockState());
            }
        }

        // Bad tree stands on stone at (4, 65, 8)
        world.set(4, 64, 8, Blocks.STONE.defaultBlockState());
        for (int y = 65; y <= 69; y++) {
            world.set(4, y, 8, Blocks.OAK_LOG.defaultBlockState());
        }
        world.set(3, 68, 8, Blocks.BEE_NEST.defaultBlockState());
        for (int x = 2; x <= 6; x++) {
            for (int y = 68; y <= 70; y++) {
                for (int z = 6; z <= 10; z++) {
                    if (!world.get(new BlockPos(x, y, z)).is(BlockTags.LOGS) && !world.get(new BlockPos(x, y, z)).is(Blocks.BEE_NEST)) {
                        world.set(x, y, z, Blocks.OAK_LEAVES.defaultBlockState());
                    }
                }
            }
        }

        // Healthy neighboring tree stands on dirt at (10, 65, 8), touching crowns along x=6..8
        for (int y = 65; y <= 69; y++) {
            world.set(10, y, 8, Blocks.OAK_LOG.defaultBlockState());
        }
        world.set(11, 68, 8, Blocks.BEE_NEST.defaultBlockState());
        for (int x = 7; x <= 12; x++) {
            for (int y = 68; y <= 70; y++) {
                for (int z = 6; z <= 10; z++) {
                    if (!world.get(new BlockPos(x, y, z)).is(BlockTags.LOGS) && !world.get(new BlockPos(x, y, z)).is(Blocks.BEE_NEST)) {
                        world.set(x, y, z, Blocks.OAK_LEAVES.defaultBlockState());
                    }
                }
            }
        }

        ChunkPos chunk = new ChunkPos(0, 0);
        NovigenTreeGuard.sweep(world.level, chunk, SEA);
        NovigenLeafSweep.sweep(world.level, chunk);

        // Bad tree trunk & orphan bee nest are gone
        for (int y = 65; y <= 69; y++) {
            assertTrue(world.get(new BlockPos(4, y, 8)).isAir(), "bad trunk should be removed at y=" + y);
        }
        assertTrue(world.get(new BlockPos(3, 68, 8)).isAir(), "orphan bee nest should be removed");
        assertTrue(world.get(new BlockPos(2, 69, 8)).isAir(), "bad tree's own outer leaves should be removed");

        // Healthy neighboring tree's trunk, nest, and canopy remain intact
        for (int y = 65; y <= 69; y++) {
            assertEquals(Blocks.OAK_LOG, world.get(new BlockPos(10, y, 8)).getBlock());
        }
        assertEquals(Blocks.BEE_NEST, world.get(new BlockPos(11, 68, 8)).getBlock());
        for (int x = 8; x <= 12; x++) {
            for (int y = 68; y <= 70; y++) {
                for (int z = 6; z <= 10; z++) {
                    if (x == 10 && y <= 69 && z == 8) continue;
                    if (x == 11 && y == 68 && z == 8) continue;
                    assertEquals(Blocks.OAK_LEAVES, world.get(new BlockPos(x, y, z)).getBlock(),
                            "healthy tree leaf stripped at (" + x + "," + y + "," + z + ")");
                }
            }
        }
    }

    @Test
    void dropUnsupportedVinesRemovesFloatingVinesAndPreservesSupportedOnes() {
        MapWorld world = new MapWorld();
        for (int x = 0; x <= 15; x++) {
            for (int z = 0; z <= 15; z++) {
                world.set(x, 64, z, Blocks.DIRT.defaultBlockState());
            }
        }

        BlockState southVine = Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, true);
        BlockState cornerVine = Blocks.VINE.defaultBlockState()
                .setValue(VineBlock.NORTH, true)
                .setValue(VineBlock.EAST, true);

        // 1. Floating ribbon in open air (nothing adjacent)
        for (int y = 68; y <= 75; y++) {
            world.set(3, y, 5, southVine);
        }

        // 2. Vine hanging from a living tree canopy
        for (int y = 65; y <= 71; y++) {
            world.set(10, y, 5, Blocks.OAK_LOG.defaultBlockState());
        }
        world.set(10, 71, 6, Blocks.OAK_LEAVES.defaultBlockState());
        world.set(10, 71, 4, southVine); // SOUTH=true faces z=5 where OAK_LOG sits at y=71
        for (int y = 66; y <= 70; y++) {
            world.set(10, y, 4, southVine); // hangs down below y=71 vine
        }

        // 3. Multi-face vine where EAST touches log (12, 70, 4), NORTH faces air, and tail only has NORTH=true
        world.set(12, 70, 4, Blocks.OAK_LOG.defaultBlockState());
        world.set(11, 70, 4, cornerVine);
        BlockState northVine = Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true);
        world.set(11, 69, 4, northVine);
        world.set(11, 68, 4, northVine);

        // 4. Cliff overhang vine
        world.set(7, 72, 10, Blocks.STONE.defaultBlockState());
        world.set(7, 71, 10, Blocks.STONE.defaultBlockState());
        for (int y = 68; y <= 72; y++) {
            world.set(7, y, 9, southVine);
        }

        NovigenLeafSweep.dropUnsupportedVines(world.level, new ChunkPos(0, 0));

        // Floating ribbon is completely gone
        for (int y = 68; y <= 75; y++) {
            assertTrue(world.get(new BlockPos(3, y, 5)).isAir(), "floating vine should be removed at y=" + y);
        }

        // Healthy tree hanging vine is preserved
        for (int y = 66; y <= 71; y++) {
            assertEquals(Blocks.VINE, world.get(new BlockPos(10, y, 4)).getBlock(), "supported vine missing at y=" + y);
        }

        // Corner vine keeps EAST (against log) and strips dead NORTH, cascading to remove dangling north-only tail below
        BlockState prunedCorner = world.get(new BlockPos(11, 70, 4));
        assertEquals(Blocks.VINE, prunedCorner.getBlock());
        assertTrue(prunedCorner.getValue(VineBlock.EAST));
        assertFalse(prunedCorner.getValue(VineBlock.NORTH));
        assertTrue(world.get(new BlockPos(11, 69, 4)).isAir());
        assertTrue(world.get(new BlockPos(11, 68, 4)).isAir());

        // Cliff overhang vine is preserved
        for (int y = 68; y <= 72; y++) {
            assertEquals(Blocks.VINE, world.get(new BlockPos(7, y, 9)).getBlock(), "cliff vine missing at y=" + y);
        }
    }

    @Test
    void treeStandingOnMangroveRootsIsPreserved() {
        MapWorld world = new MapWorld();
        world.set(6, 63, 6, Blocks.MANGROVE_ROOTS.defaultBlockState());
        for (int y = 64; y <= 68; y++) {
            world.set(6, y, 6, Blocks.OAK_LOG.defaultBlockState());
        }
        world.set(6, 69, 6, Blocks.OAK_LEAVES.defaultBlockState());

        ChunkPos chunk = new ChunkPos(0, 0);
        NovigenTreeGuard.sweep(world.level, chunk, SEA);
        NovigenLeafSweep.sweep(world.level, chunk);

        for (int y = 64; y <= 68; y++) {
            assertEquals(Blocks.OAK_LOG, world.get(new BlockPos(6, y, 6)).getBlock(), "mangrove trunk removed at y=" + y);
        }
        assertEquals(Blocks.OAK_LEAVES, world.get(new BlockPos(6, 69, 6)).getBlock(), "mangrove crown removed");
    }
}
