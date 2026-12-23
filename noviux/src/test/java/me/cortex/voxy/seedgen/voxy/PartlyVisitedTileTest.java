package me.cortex.voxy.seedgen.voxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.LodPyramid;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Far terrain that SeedGen stored without its fine levels, and a player who visits some chunks of it: nothing may disappear around them and nothing of SeedGen's may stay in them. */
class PartlyVisitedTileTest {
    private static final int GROUND = 40, SKY = 9;

    @BeforeAll
    static void boot() {
        ExactMipWriteTest.boot();
    }

    /** the chunk section at this height: ground with a rough top at y 40, and with {@code island} a block of stone in section 9 */
    private static VoxelizedSection section(Mapper mapper, int chunkX, int sectionY, int chunkZ, boolean island) {
        VoxelizedSection section = VoxelizedSection.createEmpty();
        long stone = Mapper.composeMappingId((byte) 0, mapper.getIdForBlockState(Blocks.STONE.defaultBlockState()), mapper.getIdForBiomeName("minecraft:plains"));
        Random random = new Random(chunkX * 31L + chunkZ);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int top = GROUND + random.nextInt(3);
                for (int y = 0; y < 16; y++) {
                    int worldY = sectionY * 16 + y;
                    boolean solid = worldY <= top || island && sectionY == SKY && x > 2 && x < 13 && z > 2 && z < 13;
                    section.section[y << 8 | z << 4 | x] = solid ? stone : 0L;
                    if (solid) section.lvl0NonAirCount++;
                }
            }
        }
        WorldVoxilizedSectionMipper.mipSection(section, mapper);
        return section.setPosition(chunkX, sectionY, chunkZ);
    }

    /** 32 x 32 chunks from {@code finest} up, with an island over every chunk */
    private static void fill(WorldEngine engine, int finest) {
        LadderWriter writer = new LadderWriter(engine, 0, 256, new FillStats(), true, null);
        for (int chunkX = 0; chunkX < 32; chunkX++) {
            for (int chunkZ = 0; chunkZ < 32; chunkZ++) {
                for (int y = 0; y < 16; y++) writer.writeVoxelized(section(engine.getMapper(), chunkX, y, chunkZ, true), finest);
            }
        }
        writer.endPass();
    }

    private static void visit(WorldEngine engine, int chunkX, int chunkZ) {
        for (int y = 0; y < 16; y++) WorldUpdater.insertUpdate(engine, section(engine.getMapper(), chunkX, y, chunkZ, false));
    }

    /** what the renderer finds at this block when it goes as deep as there is data: the level it ends at and whether something is there */
    private static boolean solidAt(WorldEngine engine, int x, int y, int z, int[] endsAt) {
        for (int level = 4; ; level--) {
            WorldSection section = engine.acquireIfExists(level, x >> 5 + level, y >> 5 + level, z >> 5 + level);
            assertNotNull(section, "level " + level + " at " + x + " " + y + " " + z);
            try {
                int children = section.getNonEmptyChildren() & 0xFF;
                if (level == 0 || children == 0) {
                    endsAt[0] = level;
                    return !Mapper.isAir(section._unsafeGetRawDataArray()[WorldSection.getIndex(x >> level & 31, y >> level & 31, z >> level & 31)]);
                }
                int child = WorldSection.getChildIndex(x >> 4 + level, y >> 4 + level, z >> 4 + level);
                if ((children >> child & 1) == 0) return false;
            } finally {
                section.release();
            }
        }
    }

    private static void checkGround(WorldEngine engine) {
        int[] level = new int[1];
        for (int x = 0; x < 512; x += 5) {
            for (int z = 0; z < 512; z += 5) {
                for (int y = 0; y < GROUND; y += 7) assertTrue(solidAt(engine, x, y, z, level), "hole at " + x + " " + y + " " + z);
            }
        }
    }

    @Test
    void nothingAroundAVisitedChunkDisappears() {
        for (int finest = 1; finest <= 4; finest++) {
            WorldEngine engine = ExactMipWriteTest.engine();
            fill(engine, finest);
            checkGround(engine);
            visit(engine, 13, 9);
            checkGround(engine);
            int[] level = new int[1];
            assertTrue(solidAt(engine, 13 * 16 + 5, GROUND, 9 * 16 + 5, level));
            assertEquals(0, level[0], "the visited chunk is there block for block");
            visit(engine, 12, 9);
            visit(engine, 31, 31);
            checkGround(engine);
        }
    }

    @Test
    void nothingOfTheSeedStaysInAVisitedChunk() {
        for (int finest = 1; finest <= 4; finest++) {
            WorldEngine engine = ExactMipWriteTest.engine();
            fill(engine, finest);
            visit(engine, 13, 9);
            for (int level = 0; level <= 4; level++) {
                WorldSection section = engine.acquireIfExists(level, 13 * 16 >> 5 + level, SKY * 16 >> 5 + level, 9 * 16 >> 5 + level);
                if (section == null) continue;
                for (int x = 0; x < 16; x += 1 << level) {
                    for (int z = 0; z < 16; z += 1 << level) {
                        for (int y = 0; y < 16; y += 1 << level) {
                            long voxel = section._unsafeGetRawDataArray()[WorldSection.getIndex(13 * 16 + x >> level & 31, SKY * 16 + y >> level & 31, 9 * 16 + z >> level & 31)];
                            assertTrue(Mapper.isAir(voxel), "level " + level + " of the visited chunk still shows SeedGen's island");
                        }
                    }
                }
                section.release();
            }
        }
    }

    /** the last fine section of a visited area finds out what the coarser one beside it shows, or its water would end in a wall there */
    @Test
    void theBorderOfFineSectionsKnowsTheCoarserNeighbour() {
        for (int finest = 1; finest <= 4; finest++) {
            WorldEngine engine = ExactMipWriteTest.engine();
            fill(engine, finest);
            visit(engine, 0, 9); // makes the fine sections of one section of the finest stored level, which is 32 << finest blocks wide
            int last = (1 << finest) - 1;
            int z = 9 * 16 >> 5;
            if (last < 15) {
                long[] border = new long[32 * 32];
                assertTrue(LodPyramid.borderFromCoarser(engine, 0, last, 1, z, 1, border, 0));
                for (int i = 0; i < border.length; i++) {
                    WorldSection coarse = engine.acquireIfExists(finest, last + 1 >> finest, 1 >> finest, z >> finest);
                    int y = 32 + (i >> 5), at = z * 32 + (i & 31);
                    assertEquals(coarse._unsafeGetRawDataArray()[WorldSection.getIndex((last + 1) * 32 >> finest & 31, y >> finest & 31, at >> finest & 31)], border[i]);
                    coarse.release();
                }
            }
            assertFalse(LodPyramid.borderFromCoarser(engine, 0, 0, 1, z, 1, new long[32 * 32], 0), "the section inside has a neighbour of its own level");
        }
    }

    @Test
    void whatStandsInIsNotTakenForARealChunk() {
        WorldEngine engine = ExactMipWriteTest.engine();
        fill(engine, 2);
        assertEquals(0L, ExistingChunks.find(engine, 1, 1, 0, 256, 0L));
        assertEquals(2, ExistingChunks.finestAllowed(engine, 1, 1, 0, 256, 2));
        visit(engine, 13, 9);
        assertEquals(1L << (9 - 8) * 8 + 13 - 8, ExistingChunks.find(engine, 1, 1, 0, 256, 0L));
        assertEquals(0, ExistingChunks.finestAllowed(engine, 1, 1, 0, 256, 2));
    }

    @Test
    void coarseLevelsOfARealChunkAreWorkedOutAgain() {
        WorldEngine engine = ExactMipWriteTest.engine();
        visit(engine, 13, 9);
        WorldSection coarse = engine.acquire(2, 1, SKY * 16 >> 7, 1);
        int at = WorldSection.getIndex(13 * 16 + 8 >> 2 & 31, SKY * 16 + 8 >> 2 & 31, 9 * 16 + 8 >> 2 & 31);
        coarse._unsafeGetRawDataArray()[at] = section(engine.getMapper(), 13, 0, 9, false).section[0];
        engine.markDirty(coarse);
        ExistingChunks.refreshCoarseLevels(engine, 1, 1, 0, 256, ExistingChunks.find(engine, 1, 1, 0, 256, 0L));
        assertTrue(Mapper.isAir(coarse._unsafeGetRawDataArray()[at]));
        coarse.release();
        int[] level = new int[1];
        assertTrue(solidAt(engine, 13 * 16 + 5, GROUND, 9 * 16 + 5, level));
        assertFalse(solidAt(engine, 13 * 16 + 5, GROUND + 5, 9 * 16 + 5, level));
    }

    /** chunks arrive on several threads while SeedGen stores tiles around them */
    @Test
    @Timeout(120)
    void manyThreadsLeaveNoHoles() throws InterruptedException {
        for (int round = 0; round < 6; round++) {
            WorldEngine engine = ExactMipWriteTest.engine();
            AtomicInteger next = new AtomicInteger();
            AtomicInteger failed = new AtomicInteger();
            Thread[] threads = new Thread[6];
            int finest = 1 + round % 4;
            for (int t = 0; t < threads.length; t++) {
                boolean seed = t < 2;
                int first = t;
                threads[t] = new Thread(() -> {
                    try {
                        if (seed) {
                            LadderWriter writer = new LadderWriter(engine, 0, 256, new FillStats(), true, null);
                            for (int tile = first; tile < 16; tile += 2) {
                                int tileX = tile & 3, tileZ = tile >> 2;
                                int from = ExistingChunks.finestAllowed(engine, tileX, tileZ, 0, 256, finest);
                                write(engine, writer, tileX, tileZ, from);
                                int allowed = from == 0 ? 0 : ExistingChunks.finestAllowed(engine, tileX, tileZ, 0, 256, from);
                                if (allowed < from) write(engine, writer, tileX, tileZ, allowed);
                            }
                            writer.endPass();
                        } else {
                            for (int i = next.getAndIncrement(); i < 60; i = next.getAndIncrement()) visit(engine, 8 + i % 10, 6 + i / 10);
                        }
                    } catch (Throwable e) {
                        e.printStackTrace();
                        failed.incrementAndGet();
                    }
                });
            }
            for (Thread thread : threads) {
                thread.setDaemon(true); // one that hangs must not keep the test run from ending
                thread.start();
            }
            for (Thread thread : threads) thread.join();
            assertEquals(0, failed.get());
            checkGround(engine);
            engine.free(); // throws when a section was not let go
        }
    }

    private static void write(WorldEngine engine, LadderWriter writer, int tileX, int tileZ, int finest) {
        for (int i = 0; i < 64; i++) {
            for (int y = 0; y < 16; y++) {
                VoxelizedSection section = section(engine.getMapper(), tileX * 8 + (i & 7), y, tileZ * 8 + (i >> 3), false);
                if (finest == 0) WorldUpdater.insertUpdate(engine, section);
                else writer.writeVoxelized(section, finest);
            }
        }
        writer.endTile();
    }
}
