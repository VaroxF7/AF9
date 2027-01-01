package com.ashfall.lod.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import com.ashfall.lod.storage.RocksDbSectionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChunkLedgerTest {

    @Test
    void chunksOfAnotherSeedVersionAreMissing(@TempDir Path folder) throws Exception {
        try (RocksDbSectionStore store = new RocksDbSectionStore(folder.resolve("lod"))) {
            ChunkLedger ledger = new ChunkLedger(store);
            ledger.setSeedVersion(7);
            ledger.mark(3, 4, true);
            ledger.mark(5, 4, false);
            ledger.write(ledger.takeChanges());

            ChunkLedger same = new ChunkLedger(store);
            assertTrue(same.isKnown(3, 4), "before the version is known everything counts");
            same.setSeedVersion(7);
            assertTrue(same.isKnown(3, 4));
            assertTrue(same.isKnown(5, 4));

            ChunkLedger other = new ChunkLedger(store);
            other.setSeedVersion(8);
            assertFalse(other.isKnown(3, 4));
            assertTrue(other.isKnown(5, 4), "visited chunks stay");
            assertTrue(other.isReal(5, 4));
            other.mark(6, 4, true);
            other.write(other.takeChanges());

            ChunkLedger later = new ChunkLedger(store);
            later.setSeedVersion(8);
            assertFalse(later.isKnown(3, 4), "an interrupted rebuild goes on");
            assertTrue(later.isKnown(6, 4));
        }
    }
}
