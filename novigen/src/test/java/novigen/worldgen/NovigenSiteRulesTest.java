package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a Dynamic Trees root may stand on. */
class NovigenSiteRulesTest {
    private static final int SEA = 63;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    @Test
    void aRootMadeOfRockIsRock() {
        BlockPos pos = new BlockPos(0, SEA + 5, 0);
        assertTrue(NovigenSiteRules.rootOnRock(null, Blocks.STONE.defaultBlockState(), pos, SEA));
        assertTrue(NovigenSiteRules.rootOnRock(null, Blocks.GRAVEL.defaultBlockState(), pos, SEA));
        assertTrue(NovigenSiteRules.rootOnRock(null, Blocks.ANDESITE.defaultBlockState(), pos, SEA));
        assertFalse(NovigenSiteRules.rootOnRock(null, Blocks.DIRT.defaultBlockState(), pos, SEA));
        assertFalse(NovigenSiteRules.rootOnRock(null, Blocks.GRASS_BLOCK.defaultBlockState(), pos, SEA));
        assertFalse(NovigenSiteRules.rootOnRock(null, Blocks.SAND.defaultBlockState(), pos, SEA));
        assertFalse(NovigenSiteRules.rootOnRock(null, Blocks.MANGROVE_ROOTS.defaultBlockState(), pos, SEA));
        assertFalse(NovigenSiteRules.rootOnRock(null, Blocks.MUDDY_MANGROVE_ROOTS.defaultBlockState(), pos, SEA));
    }

    @Test
    void highlandMangroveRootsStayValidAboveRootsOrMud() {
        BlockPos high = new BlockPos(0, SEA + 50, 0);
        var rootOverRoots = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> {
            if (method.getName().equals("getBlockState") || method.getName().equals("m_8055_")) {
                return Blocks.MANGROVE_ROOTS.defaultBlockState();
            }
            throw new UnsupportedOperationException(method.getName());
        });
        assertFalse(NovigenSiteRules.rootOnRock(rootOverRoots, Blocks.MANGROVE_ROOTS.defaultBlockState(), high, SEA));

        var rootOverStone = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> {
            if (method.getName().equals("getBlockState") || method.getName().equals("m_8055_")) {
                return Blocks.STONE.defaultBlockState();
            }
            throw new UnsupportedOperationException(method.getName());
        });
        assertTrue(NovigenSiteRules.rootOnRock(rootOverStone, Blocks.MANGROVE_ROOTS.defaultBlockState(), high, SEA));
    }
}
