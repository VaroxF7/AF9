package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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
 * Hanging foliage (willow and wisteria leaves, Spanish moss) is not in the leaves tag, so it stayed in the air when its crown went. Hanging roots
 * stand in for the hanging leaves and a fern for a leaf pile; the sweep takes the classification as a parameter.
 */
class NovigenHangingFoliageSweepTest {

    private static int kindOf(Block block) {
        if (block == Blocks.HANGING_ROOTS) return NovigenLeafSweep.HANGING;
        if (block == Blocks.FERN) return NovigenLeafSweep.PILE;
        return NovigenLeafSweep.NOT_FOLIAGE;
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        bindTag(Blocks.OAK_LOG, BlockTags.LOGS);
        bindTag(Blocks.OAK_LEAVES, BlockTags.LEAVES);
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
    }

    @Test
    void hangingFoliageGoesWithItsCrownAndStaysUnderAHealthyOne() {
        MapWorld world = new MapWorld();
        for (int x = -8; x <= 23; x++) {
            for (int z = -8; z <= 23; z++) {
                world.set(x, 64, z, Blocks.DIRT.defaultBlockState());
            }
        }
        BlockState hanging = Blocks.HANGING_ROOTS.defaultBlockState();

        // a healthy tree: log up to the crown, crown, hanging leaves below it
        for (int y = 65; y <= 69; y++) world.set(5, y, 5, Blocks.OAK_LOG.defaultBlockState());
        for (int x = 3; x <= 7; x++) {
            for (int z = 3; z <= 7; z++) {
                world.set(x, 70, z, Blocks.OAK_LEAVES.defaultBlockState());
            }
        }
        world.set(7, 69, 7, hanging);
        world.set(7, 68, 7, hanging);

        // hanging leaves with nothing above them: the crown is gone
        world.set(12, 69, 5, hanging);
        world.set(12, 68, 5, hanging);
        world.set(12, 67, 5, hanging);

        // under a solid block (a cliff, an overhang)
        world.set(10, 70, 10, Blocks.STONE.defaultBlockState());
        world.set(10, 69, 10, hanging);

        // a crown that floats with nothing to hold it, and what hangs below it
        for (int x = 14; x <= 16; x++) {
            for (int z = 14; z <= 16; z++) {
                world.set(x, 75, z, Blocks.OAK_LEAVES.defaultBlockState());
            }
        }
        world.set(15, 74, 15, hanging);

        // a leaf pile on the ground and one in the air
        world.set(2, 65, 12, Blocks.FERN.defaultBlockState());
        world.set(2, 80, 12, Blocks.FERN.defaultBlockState());

        ChunkPos chunk = new ChunkPos(0, 0);
        NovigenLeafSweep.sweep(world.level, chunk);
        NovigenLeafSweep.dropUnsupportedFoliage(world.level, chunk, NovigenHangingFoliageSweepTest::kindOf);

        assertEquals(hanging, world.get(7, 69, 7), "hangs from the crown of a healthy tree");
        assertEquals(hanging, world.get(7, 68, 7), "the chain below it stays too");
        assertEquals(hanging, world.get(10, 69, 10), "hangs from stone");

        assertTrue(world.get(12, 69, 5).isAir());
        assertTrue(world.get(12, 68, 5).isAir());
        assertTrue(world.get(12, 67, 5).isAir());

        assertTrue(world.get(15, 75, 15).isAir(), "floating crown removed by the crown sweep");
        assertTrue(world.get(15, 74, 15).isAir(), "and what hung from it");

        assertEquals(Blocks.FERN.defaultBlockState(), world.get(2, 65, 12), "pile on the ground stays");
        assertTrue(world.get(2, 80, 12).isAir(), "pile in the air goes");
    }

    @Test
    void aLeafHedgeOnTheGroundStillStays() {
        MapWorld world = new MapWorld();
        for (int x = -8; x <= 23; x++) {
            for (int z = -8; z <= 23; z++) {
                world.set(x, 64, z, Blocks.DIRT.defaultBlockState());
            }
        }
        world.set(5, 65, 5, Blocks.OAK_LEAVES.defaultBlockState());
        world.set(5, 66, 5, Blocks.OAK_LEAVES.defaultBlockState());
        NovigenLeafSweep.sweep(world.level, new ChunkPos(0, 0));
        assertFalse(world.get(5, 65, 5).isAir());
        assertFalse(world.get(5, 66, 5).isAir());
    }

    @Test
    void pineconesCountAsHangingFoliageAndOtherPineBlocksDoNot() {
        assertEquals(NovigenLeafSweep.HANGING, NovigenLeafSweep.foliageKindOfPath("pinecone"));
        assertEquals(NovigenLeafSweep.HANGING, NovigenLeafSweep.foliageKindOfPath("waxed_pinecone"));
        assertEquals(NovigenLeafSweep.HANGING, NovigenLeafSweep.foliageKindOfPath("hanging_willow_leaves"));
        assertEquals(NovigenLeafSweep.PILE, NovigenLeafSweep.foliageKindOfPath("oak_leaf_pile"));
        assertEquals(NovigenLeafSweep.NOT_FOLIAGE, NovigenLeafSweep.foliageKindOfPath("pine_leaves"));
        assertEquals(NovigenLeafSweep.NOT_FOLIAGE, NovigenLeafSweep.foliageKindOfPath("pine_log"));
        assertEquals(NovigenLeafSweep.NOT_FOLIAGE, NovigenLeafSweep.foliageKindOfPath("pine_sapling"));
    }
}
