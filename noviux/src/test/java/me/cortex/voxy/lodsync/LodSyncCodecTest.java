package me.cortex.voxy.lodsync;

import io.netty.buffer.Unpooled;
import me.cortex.voxy.common.config.section.SectionSerializationStorage;
import me.cortex.voxy.common.config.storage.inmemory.MemoryStorageBackend;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.internal.Cache;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A section travels from one LOD store to another whose block state and biome ids are numbered differently (as between a server and a client):
 * same blocks and biomes after the trip, parents updated, and broken data refused.
 */
class LodSyncCodecTest {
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
                if (net.minecraftforge.eventbus.api.Event.class.isAssignableFrom(nested)) cache.computeIfAbsent(nested, (Function<Class<?>, ListenerList>) c -> new ListenerList());
            }
        } catch (Throwable ignored) {
        }
        Bootstrap.bootStrap();
    }

    private static WorldEngine engine() {
        WorldEngine engine = new WorldEngine(new SectionSerializationStorage(new MemoryStorageBackend()));
        // what the instance's saving service does, synchronously: store the section, then let it go
        engine.setSaveCallback((e, section, nonBlocking, acquired) -> {
            e.storage.saveSection(section);
            section.setNotDirty();
            if (acquired) section.release();
            return true;
        });
        return engine;
    }

    @Test
    void sectionRoundTripTranslatesIds() {
        WorldEngine server = engine(), client = engine();
        Mapper sm = server.getMapper(), cm = client.getMapper();
        // different numbering on the two sides
        int sStone = sm.getIdForBlockState(Blocks.STONE.defaultBlockState()), sDirt = sm.getIdForBlockState(Blocks.DIRT.defaultBlockState());
        int sPlains = sm.getIdForBiomeName("minecraft:plains"), sDesert = sm.getIdForBiomeName("minecraft:desert");
        cm.getIdForBlockState(Blocks.GLASS.defaultBlockState());
        cm.getIdForBiomeName("minecraft:ocean");

        long id = WorldEngine.getWorldSectionId(0, 3, 2, -5);
        WorldSection sec = server.acquire(id);
        for (int x = 0; x < 32; x++) for (int y = 0; y < 32; y++) for (int z = 0; z < 32; z++) {
            int block = y < 10 ? sStone : y < 12 ? sDirt : 0;
            int biome = x < 16 ? sPlains : sDesert;
            sec.set(x, y, z, Mapper.composeMappingId((byte) (y & 15), block, biome));
        }
        server.storage.saveSection(sec);
        sec.release();

        SectionCodec.Encoded enc = SectionCodec.read(server, id);
        assertNotNull(enc);
        assertNull(SectionCodec.read(server, WorldEngine.getWorldSectionId(0, 9, 9, 9)));

        int[] blockMap = new int[64], biomeMap = new int[64];
        java.util.Arrays.fill(blockMap, -1);
        java.util.Arrays.fill(biomeMap, -1);
        for (int b : enc.blockIds()) blockMap[b] = cm.getIdForBlockState(sm.getBlockStateFromBlockId(b));
        for (int b : enc.biomeIds()) biomeMap[b] = cm.getIdForBiomeName(sm.getBiomeName(b));
        assertTrue(SectionCodec.write(client, id, enc.data(), enc.rawSize(), blockMap, biomeMap));

        WorldSection got = client.acquire(id);
        long[] data = got._unsafeGetRawDataArray();
        for (int x = 0; x < 32; x += 5) for (int y = 0; y < 32; y += 3) for (int z = 0; z < 32; z += 7) {
            long v = data[WorldSection.getIndex(x, y, z)];
            BlockState want = y < 10 ? Blocks.STONE.defaultBlockState() : y < 12 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (Mapper.getBlockId(v) == 0) {
                assertTrue(want.isAir(), "air at " + x + "," + y + "," + z);
            } else {
                assertEquals(want, cm.getBlockStateFromBlockId(Mapper.getBlockId(v)));
                assertEquals(x < 16 ? "minecraft:plains" : "minecraft:desert", cm.getBiomeName(Mapper.getBiomeId(v)));
                assertEquals(y & 15, Mapper.getLightId(v) & 0xFF);
            }
        }
        assertTrue(got.getNonEmptyBlockCount() > 0);
        got.release();
        WorldSection parent = client.acquire(1, 1, 1, -3);
        assertNotEquals(0, parent.getNonEmptyChildren(), "the parent knows its child has something");
        parent.release();
    }

    @Test
    void brokenDataIsRefused() {
        WorldEngine server = engine(), client = engine();
        int stone = server.getMapper().getIdForBlockState(Blocks.STONE.defaultBlockState());
        long id = WorldEngine.getWorldSectionId(0, 0, 0, 0);
        WorldSection sec = server.acquire(id);
        sec.set(1, 1, 1, Mapper.composeMappingId((byte) 0, stone, server.getMapper().getIdForBiomeName("minecraft:plains")));
        server.storage.saveSection(sec);
        sec.release();
        SectionCodec.Encoded enc = SectionCodec.read(server, id);
        int[] all = new int[64];
        // wrong position
        assertFalse(SectionCodec.write(client, WorldEngine.getWorldSectionId(0, 1, 0, 0), enc.data(), enc.rawSize(), all, all));
        // ids the maps do not cover
        int[] none = new int[64];
        java.util.Arrays.fill(none, -1);
        assertFalse(SectionCodec.write(client, id, enc.data(), enc.rawSize(), none, none));
        // garbage
        assertFalse(SectionCodec.write(client, id, new byte[]{1, 2, 3}, enc.rawSize(), all, all));
        assertFalse(SectionCodec.write(client, id, enc.data(), 12, all, all));
    }

    @Test
    void messagesSurviveTheWire() {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        CompoundTag tag = new CompoundTag();
        tag.putString("Name", "minecraft:stone");
        var sent = new LodNet.Section("minecraft:overworld", 42L, 7, 1234, new byte[]{9, 8, 7}, new int[]{3}, new CompoundTag[]{tag}, new int[]{1}, new String[]{"minecraft:plains"});
        sent.encode(buf);
        var got = LodNet.Section.decode(buf);
        assertEquals(sent.dimension(), got.dimension());
        assertEquals(42L, got.id());
        assertEquals(7, got.version());
        assertEquals(1234, got.rawSize());
        assertArrayEquals(sent.data(), got.data());
        assertArrayEquals(sent.stateIds(), got.stateIds());
        assertEquals(tag, got.states()[0]);
        assertEquals("minecraft:plains", got.biomes()[0]);

        var region = new LodNet.Region("minecraft:overworld", SectionCodec.regionKey(-3, 5), new long[]{1, 2, 3}, new int[]{4, 5, 6});
        buf.clear();
        region.encode(buf);
        var r2 = LodNet.Region.decode(buf);
        assertEquals(-3, SectionCodec.regionX(r2.region()));
        assertEquals(5, SectionCodec.regionZ(r2.region()));
        assertArrayEquals(region.ids(), r2.ids());
        assertArrayEquals(region.versions(), r2.versions());
    }

    @Test
    void regionsAreLevelIndependent() {
        // the same 512 block column at every level
        long r0 = SectionCodec.regionOf(WorldEngine.getWorldSectionId(0, 17, 0, -1));
        long r4 = SectionCodec.regionOf(WorldEngine.getWorldSectionId(4, 1, 0, -1));
        assertEquals(r0, r4);
        assertEquals(1, SectionCodec.regionX(r0));
        assertEquals(-1, SectionCodec.regionZ(r0));
    }

    @Test
    void coarseSectionClaimsOnlyChildrenThatArrived() {
        WorldEngine server = engine(), client = engine();
        Mapper sm = server.getMapper(), cm = client.getMapper();
        int stone = sm.getIdForBlockState(Blocks.STONE.defaultBlockState()), plains = sm.getIdForBiomeName("minecraft:plains");
        long child = WorldEngine.getWorldSectionId(0, 4, 0, 6), parent = WorldEngine.getWorldSectionId(1, 2, 0, 3);
        for (long id : new long[]{child, parent}) {
            WorldSection sec = server.acquire(id);
            for (int i = 0; i < 32; i++) sec.set(i, 0, i, Mapper.composeMappingId((byte) 15, stone, plains));
            if (sec.lvl == 0) { sec.addNonEmptyBlockCount(32); sec.updateLvl0State(); }
            else sec._unsafeSetNonEmptyChildren((byte) 0xFF); // the server has all eight
            server.storage.saveSection(sec);
            sec.release();
        }
        int[] blocks = new int[64], biomes = new int[64];
        java.util.Arrays.fill(blocks, -1);
        java.util.Arrays.fill(biomes, -1);
        blocks[0] = 0;
        blocks[stone] = cm.getIdForBlockState(Blocks.STONE.defaultBlockState());
        biomes[plains] = cm.getIdForBiomeName("minecraft:plains");
        biomes[0] = cm.getIdForBiomeName("minecraft:plains");

        SectionCodec.Encoded p = SectionCodec.read(server, parent);
        assertTrue(SectionCodec.write(client, parent, p.data(), p.rawSize(), blocks, biomes));
        WorldSection got = client.acquire(parent);
        assertEquals(0, got.getNonEmptyChildren(), "no child here yet, so none is claimed");
        got.release();

        SectionCodec.Encoded c = SectionCodec.read(server, child);
        assertTrue(SectionCodec.write(client, child, c.data(), c.rawSize(), blocks, biomes));
        got = client.acquire(parent);
        assertEquals(1 << WorldSection.getChildIndex(4, 0, 6), got.getNonEmptyChildren() & 0xFF, "the arrived child sets its bit");
        got.release();
    }
}
