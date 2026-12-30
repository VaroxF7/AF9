package com.ashfall.lod;

import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.storage.RocksDbSectionStore;
import com.ashfall.lod.storage.SectionCodec;
import com.ashfall.lod.storage.StoragePathResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.*;

class StoragePersistenceTest {

    @Test
    void sectionCodecZstdRoundTripSmallAndLargePalettesAndCorruptionCheck() {
        long key = SectionKey.pack(0, 12, -3, 45);
        VoxelSection sec = new VoxelSection(key);

        // Small palette (<= 256)
        sec.fillBox(0, 0, 0, 31, 10, 31, PackedVoxel.packOpaque(1, 2, 0, 15));
        sec.fillBox(5, 11, 5, 20, 15, 20, PackedVoxel.packFluid(2, 3, 0, 15, true, false, 0));

        byte[] encoded = SectionCodec.encode(sec);
        assertTrue(encoded.length < 4096, "ZSTD palette encoding should compress heavily, got " + encoded.length);
        assertEquals(sec.contentHash(), SectionCodec.peekHash(encoded));

        SectionCodec.DecodedSection decoded = SectionCodec.decode(encoded);
        assertEquals(sec.contentHash(), decoded.verifiedHash());
        assertEquals(sec.nonEmptyCount(), decoded.section().nonEmptyCount());
        assertEquals(sec.get(10, 12, 10), decoded.section().get(10, 12, 10));

        // Large palette (> 256 unique packed voxels -> 16-bit index path)
        VoxelSection bigPalette = new VoxelSection(SectionKey.pack(1, 1, 2, 3));
        for (int i = 0; i < 400; i++) {
            bigPalette.setByIndex(i, PackedVoxel.packOpaque(1 + i, i % 64, i % 16, 15));
        }
        byte[] bigEncoded = SectionCodec.encode(bigPalette);
        SectionCodec.DecodedSection bigDecoded = SectionCodec.decode(bigEncoded);
        assertEquals(bigPalette.contentHash(), bigDecoded.verifiedHash());
        assertEquals(bigPalette.getByIndex(399), bigDecoded.section().getByIndex(399));

        // Tampering with expected hash must throw integrity failure
        byte[] corrupted = encoded.clone();
        corrupted[16] ^= (byte) 0xFF;
        assertThrows(IllegalStateException.class, () -> SectionCodec.decode(corrupted));
    }

    @Test
    void rocksDbPersistsAcrossReopenWithPerLevelColumnFamiliesAndFastHashIndex(@TempDir Path tempDir) throws Exception {
        Path dbDir = StoragePathResolver.resolveWorldDimensionDir(tempDir, "minecraft:overworld");

        long l0Key = SectionKey.pack(0, -4, 2, 9);
        long l4Key = SectionKey.pack(4, 1, 0, -2);
        VoxelSection l0 = new VoxelSection(l0Key);
        l0.fillBox(0, 0, 0, 15, 7, 15, PackedVoxel.packOpaque(42, 7, 8, 15));
        VoxelSection l4 = new VoxelSection(l4Key);
        l4.fillBox(2, 2, 2, 6, 6, 6, PackedVoxel.packOpaque(99, 1, 0, 15));

        long l0Hash = l0.contentHash();
        long l4Hash = l4.contentHash();

        try (RocksDbSectionStore store = new RocksDbSectionStore(dbDir, 8)) {
            store.putBatch(List.of(l0, l4));
            store.putMetadata("world_seed", "987654321");
        }

        // Reopen from disk to prove true RocksDB + ZSTD persistence
        try (RocksDbSectionStore reopened = new RocksDbSectionStore(dbDir, 8)) {
            assertEquals(Optional.of("987654321"), reopened.getMetadata("world_seed"));
            assertEquals(OptionalLong.of(l0Hash), reopened.getSectionHash(l0Key));
            assertEquals(OptionalLong.of(l4Hash), reopened.getSectionHash(l4Key));

            VoxelSection loadedL0 = reopened.getSection(l0Key).orElseThrow();
            assertEquals(l0Hash, loadedL0.contentHash());
            assertEquals(l0.get(7, 3, 7), loadedL0.get(7, 3, 7));

            VoxelSection loadedL4 = reopened.getSection(l4Key).orElseThrow();
            assertEquals(l4Hash, loadedL4.contentHash());

            reopened.deleteSection(l0Key);
            assertTrue(reopened.getSection(l0Key).isEmpty());
            assertTrue(reopened.getSectionHash(l0Key).isEmpty());
        }
    }

    @Test
    void multiplayerServerHashedPathsAreDeterministicAndIsolated(@TempDir Path tempDir) {
        Path p1 = StoragePathResolver.resolveMultiplayerCacheDir(tempDir, "play.ashfall.gg:25565", "minecraft:overworld");
        Path p2 = StoragePathResolver.resolveMultiplayerCacheDir(tempDir, "PLAY.ASHFALL.GG:25565", "minecraft:overworld");
        Path p3 = StoragePathResolver.resolveMultiplayerCacheDir(tempDir, "other.server.net:25565", "minecraft:overworld");

        assertEquals(p1, p2);
        assertNotEquals(p1, p3);
        assertTrue(p1.toString().contains("ashfall_lod_cache"));
    }
}
