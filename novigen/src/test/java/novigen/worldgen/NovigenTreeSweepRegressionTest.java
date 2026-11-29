package novigen.worldgen;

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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The tree passes on cases that used to go wrong. The world's generation heightmaps answer with the flat terrain they were made from, as in
 * the game, where the features do not update them. Podzol stands in for the Dynamic Trees root block.
 */
class NovigenTreeSweepRegressionTest {
    private static final int SEA = 63;
    private static final ChunkPos CHUNK = new ChunkPos(0, 0);

    private static final NovigenDynamicRoots.Kinds KINDS = new NovigenDynamicRoots.Kinds() {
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

    private final Map<Long, BlockState> blocks = new HashMap<>();
    private WorldGenLevel level;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        bindTag(Blocks.OAK_LOG, BlockTags.LOGS);
        bindTag(Blocks.OAK_LEAVES, BlockTags.LEAVES);
        bindTag(Blocks.BIRCH_LEAVES, BlockTags.LEAVES);
        bindTag(Blocks.DIRT, BlockTags.DIRT);
        bindTag(Blocks.PODZOL, BlockTags.DIRT);
    }

    @SuppressWarnings("deprecation")
    private static void bindTag(Block block, TagKey<Block> tag) {
        block.builtInRegistryHolder().bindTags(List.of(tag));
    }

    @BeforeEach
    void flatGround() {
        level = (WorldGenLevel) Proxy.newProxyInstance(
                WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState", "m_8055_" -> get((BlockPos) args[0]);
                    case "setBlock", "m_7731_" -> {
                        blocks.put(((BlockPos) args[0]).asLong(), (BlockState) args[1]);
                        yield true;
                    }
                    case "getHeight", "m_6924_" -> 64; // the terrain as it was before the features
                    case "getMinBuildHeight", "m_141937_" -> -64;
                    case "getMaxBuildHeight", "m_151558_" -> 320;
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
        for (int x = -16; x <= 31; x++) {
            for (int z = -16; z <= 31; z++) set(x, 63, z, Blocks.DIRT);
        }
    }

    private BlockState get(BlockPos pos) {
        return blocks.getOrDefault(pos.asLong(), Blocks.AIR.defaultBlockState());
    }

    private Block at(int x, int y, int z) {
        return get(new BlockPos(x, y, z)).getBlock();
    }

    private void set(int x, int y, int z, Block block) {
        blocks.put(BlockPos.asLong(x, y, z), block.defaultBlockState());
    }

    private void crown(int x, int y, int z, Block leaves) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    if (at(x + dx, y + dy, z + dz) == Blocks.AIR) set(x + dx, y + dy, z + dz, leaves);
                }
            }
        }
    }

    private void sweeps() {
        NovigenTreeGuard.sweep(level, CHUNK, SEA, KINDS);
        NovigenLeafSweep.sweep(level, CHUNK);
        NovigenDynamicRoots.sweep(level, CHUNK, KINDS);
    }

    @Test
    void aCrownHighAboveTheOldSurfaceWithNothingUnderItIsRemoved() {
        crown(5, 90, 5, Blocks.OAK_LEAVES);

        sweeps();

        assertTrue(get(new BlockPos(5, 90, 5)).isAir(), "floating crown");
    }

    @Test
    void aTrunkHangingInTheAirIsRemovedWithItsCrown() {
        for (int y = 70; y <= 74; y++) set(5, y, 5, Blocks.OAK_LOG);
        crown(5, 74, 5, Blocks.OAK_LEAVES);

        sweeps();

        for (int y = 70; y <= 74; y++) assertTrue(get(new BlockPos(5, y, 5)).isAir(), "trunk at y=" + y);
        assertTrue(get(new BlockPos(6, 75, 6)).isAir(), "crown");
    }

    @Test
    void aTreeOnARootBlockOverASingleAirBlockOverWaterIsRemoved() {
        set(5, 62, 5, Blocks.DIRT);
        set(5, 63, 5, Blocks.WATER);
        set(5, 66, 5, Blocks.PODZOL);
        for (int y = 67; y <= 70; y++) set(5, y, 5, Blocks.OAK_LOG);
        crown(5, 70, 5, Blocks.OAK_LEAVES);

        sweeps();

        assertTrue(get(new BlockPos(5, 66, 5)).isAir(), "root block");
        assertTrue(get(new BlockPos(5, 68, 5)).isAir(), "trunk");
    }

    @Test
    void aSideBranchRestingOnRockDoesNotCondemnTheTree() {
        set(5, 63, 5, Blocks.PODZOL);
        for (int y = 64; y <= 69; y++) set(5, y, 5, Blocks.OAK_LOG);
        set(6, 66, 5, Blocks.OAK_LOG);
        set(6, 65, 5, Blocks.STONE);
        set(6, 64, 5, Blocks.STONE);
        crown(5, 69, 5, Blocks.OAK_LEAVES);

        sweeps();

        for (int y = 64; y <= 69; y++) assertEquals(Blocks.OAK_LOG, at(5, y, 5), "trunk at y=" + y);
        assertEquals(Blocks.PODZOL, at(5, 63, 5));
        assertEquals(Blocks.OAK_LEAVES, at(6, 70, 6));
    }

    @Test
    void aTreeOnRockGoesAndLeavesNoRootBlockBehind() {
        set(5, 62, 5, Blocks.STONE);
        set(5, 63, 5, Blocks.STONE);
        for (int y = 64; y <= 69; y++) set(5, y, 5, Blocks.OAK_LOG);
        crown(5, 69, 5, Blocks.OAK_LEAVES);
        set(20, 63, 20, Blocks.PODZOL); // a root block whose tree is already gone, far inside the next chunk

        sweeps();

        assertTrue(get(new BlockPos(5, 65, 5)).isAir());
        assertTrue(get(new BlockPos(6, 70, 6)).isAir());
        assertEquals(Blocks.DIRT, at(20, 63, 20));
    }

    @Test
    void aSecondKindOfLeavesOnTheSameTrunkStays() {
        for (int y = 64; y <= 72; y++) set(5, y, 5, Blocks.OAK_LOG);
        crown(5, 68, 5, Blocks.OAK_LEAVES);
        crown(5, 72, 5, Blocks.BIRCH_LEAVES);

        sweeps();

        assertEquals(Blocks.OAK_LEAVES, at(6, 68, 5));
        assertEquals(Blocks.BIRCH_LEAVES, at(6, 73, 5));
        assertEquals(Blocks.OAK_LOG, at(5, 70, 5));
    }

    @Test
    void aTrunkThatStepsDiagonallyKeepsItsCrown() {
        set(4, 64, 5, Blocks.OAK_LOG);
        set(4, 65, 5, Blocks.OAK_LOG);
        set(5, 66, 5, Blocks.OAK_LOG);
        set(6, 67, 5, Blocks.OAK_LOG);
        set(7, 68, 5, Blocks.OAK_LOG);
        crown(7, 69, 5, Blocks.OAK_LEAVES);

        sweeps();

        assertEquals(Blocks.OAK_LOG, at(7, 68, 5));
        assertEquals(Blocks.OAK_LEAVES, at(7, 69, 5));
    }

    @Test
    void aVeryBigCrownIsKeptWhole() {
        for (int y = 64; y <= 76; y++) set(8, y, 8, Blocks.OAK_LOG);
        for (int x = 2; x <= 14; x++) {
            for (int z = 2; z <= 14; z++) {
                for (int y = 72; y <= 80; y++) if (at(x, y, z) == Blocks.AIR) set(x, y, z, Blocks.OAK_LEAVES);
            }
        }

        sweeps();

        for (int x = 2; x <= 14; x++) {
            for (int z = 2; z <= 14; z++) {
                for (int y = 77; y <= 80; y++) assertEquals(Blocks.OAK_LEAVES, at(x, y, z), x + " " + y + " " + z);
            }
        }
    }

    @Test
    void aTreeOnWaterloggedMangroveRootsStays() {
        blocks.put(BlockPos.asLong(5, 64, 5),
                Blocks.MANGROVE_ROOTS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        for (int y = 65; y <= 69; y++) set(5, y, 5, Blocks.OAK_LOG);
        crown(5, 69, 5, Blocks.OAK_LEAVES);

        sweeps();

        assertEquals(Blocks.OAK_LOG, at(5, 67, 5));
        assertEquals(Blocks.OAK_LEAVES, at(6, 70, 6));
    }

    @Test
    void aBareBeamBuiltIntoAWallStays() {
        for (int y = 64; y <= 66; y++) {
            set(4, y, 5, Blocks.OAK_PLANKS);
            set(8, y, 5, Blocks.OAK_PLANKS);
        }
        for (int x = 5; x <= 7; x++) set(x, 66, 5, Blocks.OAK_LOG);

        sweeps();

        for (int x = 5; x <= 7; x++) assertEquals(Blocks.OAK_LOG, at(x, 66, 5));
    }
}
