package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.common.config.section.SectionSerializationStorage;
import me.cortex.voxy.common.config.storage.inmemory.MemoryStorageBackend;
import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.internal.Cache;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Random;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Far tiles are written from level-0 voxels mipped by Voxy's own section mipper, through {@link LadderWriter#writeVoxelized}. The stored levels 1..4 must be
 * the very words {@link WorldUpdater#insertUpdate} stores for a real chunk (which is the reference for what the LODs of real chunks look like), and level 0 must stay empty.
 */
class ExactMipWriteTest {
    private static final BlockState[] BLOCKS = new BlockState[7];

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void boot() {
        SharedConstants.tryDetectVersion();
        try { // Forge 47.4: Bootstrap starts the network handshake, whose events need listener lists the event transformer would have made
            Class<?> networkEvent = Class.forName("net.minecraftforge.network.NetworkEvent");
            Field f = EventListenerHelper.class.getDeclaredField("listeners");
            f.setAccessible(true);
            Cache<Class<?>, ListenerList> cache = (Cache<Class<?>, ListenerList>) f.get(null);
            cache.computeIfAbsent(networkEvent, (Function<Class<?>, ListenerList>) c -> new ListenerList());
            for (Class<?> nested : networkEvent.getDeclaredClasses()) {
                if (Event.class.isAssignableFrom(nested)) cache.computeIfAbsent(nested, (Function<Class<?>, ListenerList>) c -> new ListenerList());
            }
        } catch (Throwable ignored) {
        }
        Bootstrap.bootStrap();
        BLOCKS[0] = Blocks.STONE.defaultBlockState();
        BLOCKS[1] = Blocks.GRASS_BLOCK.defaultBlockState();
        BLOCKS[2] = Blocks.WATER.defaultBlockState();
        BLOCKS[3] = Blocks.SNOW.defaultBlockState();
        BLOCKS[4] = Blocks.OAK_LEAVES.defaultBlockState();
        BLOCKS[5] = Blocks.DIRT.defaultBlockState();
        BLOCKS[6] = Blocks.SAND.defaultBlockState();
    }

    private static WorldEngine engine() {
        WorldEngine engine = new WorldEngine(new SectionSerializationStorage(new MemoryStorageBackend()));
        // no saving service in a unit test: save inline, so a released dirty section is stored instead of
        // bouncing between WorldEngine.saveSection and ActiveSectionTracker.tryUnload forever
        engine.setSaveCallback((eng, section, nonBlocking, alreadyAcquired) -> {
            if (!alreadyAcquired) section.acquire();
            section.setNotDirty();
            eng.storage.saveSection(section);
            section.release();
            return true;
        });
        return engine;
    }

    /** a hilly chunk section: a stone body under a surface of mixed blocks, water in the low parts, snow and leaves standing on top */
    private static VoxelizedSection section(Mapper mapper, Random random, int cx, int sy, int cz) {
        int[] ids = new int[BLOCKS.length];
        for (int i = 0; i < ids.length; i++) ids[i] = mapper.getIdForBlockState(BLOCKS[i]);
        int biome = mapper.getIdForBiomeName("minecraft:plains");
        VoxelizedSection section = VoxelizedSection.createEmpty();
        long[] voxels = section.section;
        int nonAir = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int ground = 3 + random.nextInt(11);
                int top = random.nextInt(4) == 0 ? ground + 1 + random.nextInt(4) : ground;
                for (int y = 0; y < 16; y++) {
                    long voxel;
                    if (y <= ground) {
                        voxel = Mapper.composeMappingId((byte) 0, ids[y == ground ? 1 + random.nextInt(2) * 4 : (random.nextInt(5) == 0 ? 5 : 0)], biome);
                    } else if (y <= top) {
                        voxel = Mapper.composeMappingId((byte) random.nextInt(16), ids[random.nextBoolean() ? 3 : 4], biome);
                    } else if (y < 6) {
                        voxel = Mapper.composeMappingId((byte) 15, ids[2], biome);
                    } else {
                        voxel = Mapper.airWithLight(random.nextInt(16));
                    }
                    voxels[y << 8 | z << 4 | x] = voxel;
                    if (!Mapper.isAir(voxel)) nonAir++;
                }
            }
        }
        section.lvl0NonAirCount = nonAir;
        WorldVoxilizedSectionMipper.mipSection(section, mapper);
        return section.setPosition(cx, sy, cz);
    }

    @Test
    void levelsOneToFourEqualWhatARealChunkStores() {
        WorldEngine real = engine();
        WorldEngine exact = engine();
        FillStats stats = new FillStats();
        LadderWriter writer = new LadderWriter(exact, -96, 512, stats, true, null);
        int[][] chunks = {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {-3, 5}, {17, -9}, {2, 3}};
        for (int c = 0; c < chunks.length; c++) {
            for (int sy = -2; sy < 4; sy++) {
                // both engines register the same blocks in the same order, so the mapping ids are the same words
                VoxelizedSection a = section(real.getMapper(), new Random(1000 + c * 31 + sy), chunks[c][0], sy, chunks[c][1]);
                VoxelizedSection b = section(exact.getMapper(), new Random(1000 + c * 31 + sy), chunks[c][0], sy, chunks[c][1]);
                assertArrayEquals(a.section, b.section, "same voxels and mips before writing");
                WorldUpdater.insertUpdate(real, a);
                writer.writeVoxelized(b, 1);
            }
        }
        writer.endPass();
        for (int c = 0; c < chunks.length; c++) {
            for (int sy = -2; sy < 4; sy++) {
                for (int level = 1; level <= 4; level++) {
                    int x = chunks[c][0] >> (level + 1), y = sy >> (level + 1), z = chunks[c][1] >> (level + 1);
                    WorldSection r = real.acquire(level, x, y, z);
                    WorldSection e = exact.acquire(level, x, y, z);
                    try {
                        assertArrayEquals(r._unsafeGetRawDataArray(), e._unsafeGetRawDataArray(), "level " + level + " section " + x + "," + y + "," + z);
                    } finally {
                        r.release();
                        e.release();
                    }
                }
            }
        }
        // level 0 holds nothing in the far-tile engine
        WorldSection zero = exact.acquire(0, 0, 0, 0);
        try {
            long[] data = zero._unsafeGetRawDataArray();
            assertTrue(Arrays.stream(data).allMatch(Mapper::isAir), "no level-0 data is stored for far tiles");
        } finally {
            zero.release();
        }
    }
}
