package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Boulder sites (cliff tops, ledges, summits, high ground) and what a Dynamic Trees root may stand on. */
class NovigenSiteRulesTest {
    private static final int SEA = 63;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    /** a world that only answers getHeight(type, x, z) */
    private static WorldGenLevel terrain(IntBinaryOperator height) {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> {
            if (method.getName().equals("getHeight") && args.length == 3 && args[0] instanceof Heightmap.Types) {
                return height.applyAsInt((Integer) args[1], (Integer) args[2]);
            }
            throw new UnsupportedOperationException(method.getName());
        });
    }

    @Test
    void flatLowlandIsABoulderSite() {
        var level = terrain((x, z) -> 70);
        assertTrue(NovigenSiteRules.boulderSiteOk(level, 0, 70, 0, SEA));
    }

    @Test
    void theFlatTopOfACliffIsNot() {
        // a plateau at 100 that falls 30 blocks away 6 blocks east: flat within 3 blocks (what the old check looked at), a cliff at 5-9
        var level = terrain((x, z) -> x > 5 ? 70 : 100);
        assertTrue(NovigenSiteRules.cliffy(level, 0, 100, 0));
        assertFalse(NovigenSiteRules.boulderSiteOk(level, 0, 100, 0, SEA));
    }

    @Test
    void aLedgeOnACliffFaceIsNot() {
        // a terrace at y 90 on a slope that climbs 12 blocks per 4 blocks
        var level = terrain((x, z) -> Math.abs(x) <= 2 ? 90 : 90 + (Math.abs(x) - 2) * 3 * (x > 0 ? 1 : -1));
        assertFalse(NovigenSiteRules.boulderSiteOk(level, 0, 90, 0, SEA));
    }

    @Test
    void aSummitIsNot() {
        var level = terrain((x, z) -> 140 - Math.min(40, (Math.abs(x) + Math.abs(z)) * 2));
        assertTrue(NovigenSiteRules.cliffy(level, 0, 140, 0));
    }

    @Test
    void gentleHighGroundIsStillTooHigh() {
        var level = terrain((x, z) -> 130);
        assertFalse(NovigenSiteRules.cliffy(level, 0, 130, 0));
        assertFalse(NovigenSiteRules.boulderSiteOk(level, 0, 130, 0, SEA));
    }

    @Test
    void gentleFoothillsAreFine() {
        var level = terrain((x, z) -> 90 + x / 4);
        assertTrue(NovigenSiteRules.boulderSiteOk(level, 0, 90, 0, SEA));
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
