package com.ashfall.lod;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.sync.AnalyticalTerrainFeeder;
import com.ashfall.lod.sync.AshfallTerrainBridge;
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

    @Test
    void ashfallTerrainBridgeMatchesTerrainQueryApiContractAndFeedsHydrology() throws Exception {
        // Synthetic stub matching @terrain's exact #11 ITerrainQueryApi record/method contract
        FakeTerrainApi stub = new FakeTerrainApi();
        AshfallTerrainBridge bridge = new AshfallTerrainBridge(
                stub,
                blockId -> switch (blockId) {
                    case "minecraft:grass_block" -> 10;
                    case "ashfall_terrain:granite" -> 11;
                    default -> 1;
                },
                biomeId -> 7,
                20, // waterModelId
                1,  // stone
                63
        );

        LodOctree octree = new LodOctree();
        try (AnalyticalTerrainFeeder feeder = new AnalyticalTerrainFeeder(bridge, 1)) {
            long l2Key = SectionKey.pack(2, 0, 0, 0); // Y = 0..128 at 4-block voxels
            VoxelSection sec = feeder.generateSection(octree, "minecraft:overworld", 42L, l2Key);
            assertFalse(sec.isEmpty());
            // Verify stream/waterfall fluid voxels were baked into the section
            boolean hasFluid = false;
            for (long v : sec.rawVoxelsUnsafe()) {
                if (PackedVoxel.isFluid(v) && PackedVoxel.isFallingFluid(v)) {
                    hasFluid = true;
                    break;
                }
            }
            assertTrue(hasFluid, "AnalyticalTerrainFeeder must preserve waterfall/stream hydrology voxels");
        }
    }

    // Exact #11 ITerrainQueryApi contract test stub
    public enum FakeHydroKind { NONE, STREAM, RIVER, ALPINE_LAKE, WATERFALL }

    public record FakeHydrologySample(
            FakeHydroKind kind, int waterSurfaceY, int bedY, byte flowDirIndex,
            float flowDirX, float flowDirZ, float discharge, boolean cascade
    ) {}

    public record FakeColumnSample(
            int blockX, int blockZ, int surfaceY, int waterSurfaceY, String biomeId,
            String surfaceRockId, String topBlockId, String subsurfaceBlockId,
            float temperature, float humidity, float mountainMask, float slope,
            FakeHydrologySample hydrology
    ) {}

    public record FakeGridSample(
            int originBlockX, int originBlockZ, int step, int sizeX, int sizeZ,
            int[] surfaceY, int[] waterSurfaceY, String[] biomeIds, String[] surfaceRockIds,
            String[] topBlockIds, byte[] hydrologyKinds, byte[] flowDirs,
            int[] hydrologyBedY, float[] discharge
    ) {}

    public static final class FakeTerrainApi {
        public FakeColumnSample sampleColumn(long seed, int bx, int bz, int seaLevel) {
            return new FakeColumnSample(bx, bz, 60, 68, "ashfall_terrain:alpine",
                    "ashfall_terrain:granite", "minecraft:grass_block", "ashfall_terrain:granite",
                    0.4f, 0.7f, 0.8f, 0.5f,
                    new FakeHydrologySample(FakeHydroKind.WATERFALL, 68, 60, (byte) 2, 1f, 0f, 3.0f, true));
        }

        public FakeGridSample sampleGrid(long seed, int ox, int oz, int step, int sx, int sz, int seaLevel) {
            int n = sx * sz;
            int[] sy = new int[n];
            int[] wy = new int[n];
            String[] biomes = new String[n];
            String[] rocks = new String[n];
            String[] tops = new String[n];
            byte[] hk = new byte[n];
            byte[] dirs = new byte[n];
            int[] bedY = new int[n];
            float[] dis = new float[n];
            for (int i = 0; i < n; i++) {
                sy[i] = 60;
                wy[i] = (i % 4 == 0) ? 72 : Integer.MIN_VALUE;
                biomes[i] = "ashfall_terrain:alpine";
                rocks[i] = "ashfall_terrain:granite";
                tops[i] = "minecraft:grass_block";
                hk[i] = (byte) ((i % 4 == 0) ? 4 : 0); // 4 = WATERFALL
                dirs[i] = 2;
                bedY[i] = 60;
                dis[i] = 2.0f;
            }
            return new FakeGridSample(ox, oz, step, sx, sz, sy, wy, biomes, rocks, tops, hk, dirs, bedY, dis);
        }
    }
}
