package com.ashfall.lod;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.sync.BandwidthThrottler;
import com.ashfall.lod.sync.ClientSyncController;
import com.ashfall.lod.sync.LodSyncProtocol;
import com.ashfall.lod.sync.ServerLodDaemon;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class MultiplayerSyncProtocolTest {

    @Test
    void protocolPacketsRoundTripCleanly() {
        var hs = new LodSyncProtocol.Handshake(1, 512, 1024);
        assertEquals(hs, LodSyncProtocol.Handshake.decode(hs.encode()));

        float[] planes = new float[24];
        planes[0] = 1f;
        planes[23] = -50f;
        var req = new LodSyncProtocol.ClientSyncRequest(
                "minecraft:overworld", 4, 2, -6, 16, 4, planes,
                Map.of(SectionKey.pack(0, 1, 2, 3), 0x123456789ABCDEF0L)
        );
        var reqDec = LodSyncProtocol.ClientSyncRequest.decode(req.encode());
        assertEquals(req.dimensionId(), reqDec.dimensionId());
        assertEquals(req.centerSectionX(), reqDec.centerSectionX());
        assertEquals(req.knownSectionHashes(), reqDec.knownSectionHashes());
        assertArrayEquals(req.frustumPlanes24(), reqDec.frustumPlanes24());

        var edit = new LodSyncProtocol.ServerBlockEditDelta(
                "minecraft:overworld", SectionKey.pack(0, 0, 0, 0), 999L,
                List.of(new LodSyncProtocol.ServerBlockEditDelta.VoxelEdit(1234, PackedVoxel.packOpaque(5, 1, 0, 15)))
        );
        var editDec = LodSyncProtocol.ServerBlockEditDelta.decode(edit.encode());
        assertEquals(edit.newVersionHash(), editDec.newVersionHash());
        assertEquals(edit.edits(), editDec.edits());
    }

    @Test
    void mpDeltaHashSyncSkipsUnchangedSectionsThrottlesAndPushesLiveEdits(@TempDir Path tempDir) throws Exception {
        AtomicLong virtualNanos = new AtomicLong(0L);
        AtomicLong virtualMillis = new AtomicLong(0L);

        LodConfig cfg = LodConfig.defaults().setMaxKbpsPerPlayer(128).setStorageWriteBufferMb(4);
        BandwidthThrottler throttler = new BandwidthThrottler(128, virtualNanos::get);

        Path serverDir = tempDir.resolve("server_world");
        Path clientDir = tempDir.resolve("client_game");

        try (ServerLodDaemon server = new ServerLodDaemon(serverDir, cfg, throttler);
             ClientSyncController client = new ClientSyncController(cfg, virtualMillis::get)) {

            client.openMultiplayer(clientDir, "play.ashfall.gg:25565", "minecraft:overworld");
            assertEquals(ClientSyncController.Mode.AWAITING_SERVER_HANDSHAKE, client.mode());

            client.onServerHandshake(server.createHandshake());
            assertEquals(ClientSyncController.Mode.MULTIPLAYER_ASHFALL, client.mode());

            // Populate 2 sections on server (near & far)
            long nearKey = SectionKey.pack(0, 0, 0, 0);
            long farKey = SectionKey.pack(0, 5, 0, 0);
            VoxelSection sNear = new VoxelSection(nearKey);
            sNear.fillBox(0, 0, 0, 10, 5, 10, PackedVoxel.packOpaque(3, 1, 0, 15));
            VoxelSection sFar = new VoxelSection(farKey);
            sFar.fillBox(0, 0, 0, 10, 5, 10, PackedVoxel.packOpaque(4, 2, 0, 15));

            server.ingestSection("minecraft:overworld", sNear);
            server.ingestSection("minecraft:overworld", sFar);

            // Round 1: client has empty cache -> server enqueues missing sections
            var req1 = client.buildSyncRequest(0, 0, 0, 16, 4, new float[24]);
            int queued1 = server.handleSyncRequest("player-1", req1);
            assertTrue(queued1 >= 2, "Expected missing sections queued, got " + queued1);

            List<LodSyncProtocol.ServerSectionDelta> batch = server.drainThrottledDeltas("player-1", 32);
            assertFalse(batch.isEmpty());
            // Nearest L0 section should arrive before far L0 section
            int nearIdx = -1, farIdx = -1;
            for (int i = 0; i < batch.size(); i++) {
                if (batch.get(i).sectionKey() == nearKey) nearIdx = i;
                if (batch.get(i).sectionKey() == farKey) farIdx = i;
                client.applyServerSectionDelta(batch.get(i));
            }
            assertTrue(nearIdx >= 0 && farIdx >= 0 && nearIdx < farIdx, "Near section must stream before far section");

            // Round 2: client resends sync request with known hashes -> server MUST send 0 redundant sections!
            var req2 = client.buildSyncRequest(0, 0, 0, 16, 4, new float[24]);
            int queued2 = server.handleSyncRequest("player-1", req2);
            assertEquals(0, queued2, "Up-to-date client must receive 0 redundant sections");

            // Round 3: live block edit on server pushes compact delta and keeps client hash identical
            long editedVoxel = PackedVoxel.packOpaque(77, 1, 12, 15);
            var liveDeltas = server.applyLiveBlockEdit("minecraft:overworld", 2, 2, 2, editedVoxel);
            List<LodSyncProtocol.ServerBlockEditDelta> p1Deltas = liveDeltas.get("player-1");
            assertNotNull(p1Deltas);
            assertFalse(p1Deltas.isEmpty());
            for (var d : p1Deltas) {
                assertTrue(client.applyServerBlockEditDelta(d), "Live block edit delta must match server XXHash64");
            }
            assertEquals(editedVoxel, client.octree().getSection(nearKey).get(2, 2, 2));
        }
    }

    @Test
    void clientAutomaticallyFallsBackOnVanillaServer(@TempDir Path tempDir) throws Exception {
        AtomicLong clockMs = new AtomicLong(1000L);
        LodConfig cfg = LodConfig.defaults().setVanillaFallbackHandshakeTimeoutMs(2000).setStorageWriteBufferMb(4);

        try (ClientSyncController client = new ClientSyncController(cfg, clockMs::get)) {
            client.openMultiplayer(tempDir, "vanilla.minecraft.net:25565", "minecraft:overworld");
            assertEquals(ClientSyncController.Mode.AWAITING_SERVER_HANDSHAKE, client.tickHandshakeTimeout());

            clockMs.addAndGet(2500L);
            assertEquals(ClientSyncController.Mode.MULTIPLAYER_VANILLA_FALLBACK, client.tickHandshakeTimeout());

            // In vanilla fallback, locally received chunks still populate octree + MP RocksDB cache
            VoxelSection local = new VoxelSection(SectionKey.pack(0, 1, 2, 3));
            local.set(4, 4, 4, PackedVoxel.packOpaque(9, 0, 0, 15));
            client.ingestLocalSection(local);
            assertNotNull(client.octree().getSection(SectionKey.pack(4, 0, 0, 0)));
        }
    }
}
