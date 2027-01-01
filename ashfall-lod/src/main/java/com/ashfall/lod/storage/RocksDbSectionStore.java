package com.ashfall.lod.storage;

import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import org.rocksdb.ColumnFamilyDescriptor;
import org.rocksdb.ColumnFamilyHandle;
import org.rocksdb.ColumnFamilyOptions;
import org.rocksdb.CompressionType;
import org.rocksdb.DBOptions;
import org.rocksdb.RocksDB;
import org.rocksdb.RocksDBException;
import org.rocksdb.RocksIterator;
import org.rocksdb.WriteBatch;
import org.rocksdb.WriteOptions;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Sharded <strong>RocksDB + ZSTD</strong> persistent per-dimension voxel section store.
 *
 * <p>Uses dedicated Column Families for each octree LOD level ({@code lod_0 .. lod_4}) plus
 * a {@code hashes} index CF so delta-sync hash queries avoid reading/decompressing full sections.
 */
public final class RocksDbSectionStore implements AutoCloseable {

    private static final String CF_HASHES = "hashes";
    private static final String CF_META = "meta";

    static {
        RocksDB.loadLibrary();
    }

    private final Path dbPath;
    private final DBOptions dbOptions;
    private final List<ColumnFamilyOptions> cfOptionsList = new ArrayList<>();
    private final List<ColumnFamilyHandle> cfHandles = new ArrayList<>();
    private final RocksDB db;

    private final ColumnFamilyHandle[] lodHandles = new ColumnFamilyHandle[SectionKey.NUM_LEVELS];
    private final ColumnFamilyHandle hashesHandle;
    private final ColumnFamilyHandle metaHandle;
    private final WriteOptions writeOptions;
    private volatile boolean closed = false;

    public RocksDbSectionStore(Path dbPath) throws IOException {
        this(dbPath, 32);
    }

    public RocksDbSectionStore(Path dbPath, int writeBufferMb) throws IOException {
        this.dbPath = dbPath;
        Files.createDirectories(dbPath);

        this.dbOptions = new DBOptions()
                .setCreateIfMissing(true)
                .setCreateMissingColumnFamilies(true)
                .setMaxBackgroundJobs(Math.max(2, Runtime.getRuntime().availableProcessors() / 2));

        List<ColumnFamilyDescriptor> descriptors = new ArrayList<>();
        // Default CF is required by RocksDB
        descriptors.add(makeCfDescriptor(RocksDB.DEFAULT_COLUMN_FAMILY, writeBufferMb));
        for (int lvl = 0; lvl < SectionKey.NUM_LEVELS; lvl++) {
            descriptors.add(makeCfDescriptor(("lod_" + lvl).getBytes(StandardCharsets.UTF_8), writeBufferMb));
        }
        descriptors.add(makeCfDescriptor(CF_HASHES.getBytes(StandardCharsets.UTF_8), 8));
        descriptors.add(makeCfDescriptor(CF_META.getBytes(StandardCharsets.UTF_8), 4));

        try {
            this.db = RocksDB.open(dbOptions, dbPath.toAbsolutePath().toString(), descriptors, cfHandles);
        } catch (RocksDBException e) {
            closeResourcesOnFailure();
            throw new IOException("Failed to open Ashfall LOD RocksDB at " + dbPath, e);
        }

        // Index 0 is default CF, 1..5 are lod_0..lod_4, 6 is hashes, 7 is meta
        for (int lvl = 0; lvl < SectionKey.NUM_LEVELS; lvl++) {
            this.lodHandles[lvl] = cfHandles.get(1 + lvl);
        }
        this.hashesHandle = cfHandles.get(1 + SectionKey.NUM_LEVELS);
        this.metaHandle = cfHandles.get(2 + SectionKey.NUM_LEVELS);
        this.writeOptions = new WriteOptions().setDisableWAL(false);
    }

    private ColumnFamilyDescriptor makeCfDescriptor(byte[] name, int writeBufferMb) {
        ColumnFamilyOptions opts = new ColumnFamilyOptions()
                .setCompressionType(CompressionType.ZSTD_COMPRESSION)
                .setWriteBufferSize((long) writeBufferMb * 1024L * 1024L)
                .setMaxWriteBufferNumber(3);
        cfOptionsList.add(opts);
        return new ColumnFamilyDescriptor(name, opts);
    }

    public Path dbPath() {
        return dbPath;
    }

    public void putSection(VoxelSection section) throws IOException {
        ensureOpen();
        long key = section.key();
        byte[] keyBytes = encodeLongKey(key);
        byte[] encoded = SectionCodec.encode(section);
        byte[] hashBytes = encodeLongKey(section.contentHash());

        try (WriteBatch batch = new WriteBatch()) {
            batch.put(lodHandles[SectionKey.level(key)], keyBytes, encoded);
            batch.put(hashesHandle, keyBytes, hashBytes);
            db.write(writeOptions, batch);
        } catch (RocksDBException e) {
            throw new IOException("Failed to store section " + SectionKey.format(key), e);
        }
    }

    public void putBatch(Collection<VoxelSection> sections) throws IOException {
        ensureOpen();
        if (sections.isEmpty()) {
            return;
        }
        try (WriteBatch batch = new WriteBatch()) {
            for (VoxelSection section : sections) {
                long key = section.key();
                byte[] keyBytes = encodeLongKey(key);
                batch.put(lodHandles[SectionKey.level(key)], keyBytes, SectionCodec.encode(section));
                batch.put(hashesHandle, keyBytes, encodeLongKey(section.contentHash()));
            }
            db.write(writeOptions, batch);
        } catch (RocksDBException e) {
            throw new IOException("Failed to commit LOD section batch (" + sections.size() + " sections)", e);
        }
    }

    public Optional<VoxelSection> getSection(long sectionKey) throws IOException {
        ensureOpen();
        byte[] keyBytes = encodeLongKey(sectionKey);
        try {
            byte[] encoded = db.get(lodHandles[SectionKey.level(sectionKey)], keyBytes);
            if (encoded == null) {
                return Optional.empty();
            }
            return Optional.of(SectionCodec.decode(encoded).section());
        } catch (RocksDBException e) {
            throw new IOException("Failed to read section " + SectionKey.format(sectionKey), e);
        }
    }

    public Optional<byte[]> getEncodedSection(long sectionKey) throws IOException {
        ensureOpen();
        try {
            return Optional.ofNullable(db.get(lodHandles[SectionKey.level(sectionKey)], encodeLongKey(sectionKey)));
        } catch (RocksDBException e) {
            throw new IOException("Failed to read raw section " + SectionKey.format(sectionKey), e);
        }
    }

    public void putEncodedSection(long sectionKey, byte[] encoded, long versionHash) throws IOException {
        ensureOpen();
        byte[] keyBytes = encodeLongKey(sectionKey);
        try (WriteBatch batch = new WriteBatch()) {
            batch.put(lodHandles[SectionKey.level(sectionKey)], keyBytes, encoded);
            batch.put(hashesHandle, keyBytes, encodeLongKey(versionHash));
            db.write(writeOptions, batch);
        } catch (RocksDBException e) {
            throw new IOException("Failed to write raw section " + SectionKey.format(sectionKey), e);
        }
    }

    /** One already encoded section for {@link #putEncodedBatch}. */
    public record EncodedSection(long key, byte[] data, long version) {}

    /** Writes several already encoded sections in one atomic step. */
    public void putEncodedBatch(Collection<EncodedSection> sections) throws IOException {
        ensureOpen();
        if (sections.isEmpty()) {
            return;
        }
        try (WriteBatch batch = new WriteBatch()) {
            for (EncodedSection section : sections) {
                byte[] keyBytes = encodeLongKey(section.key());
                batch.put(lodHandles[SectionKey.level(section.key())], keyBytes, section.data());
                batch.put(hashesHandle, keyBytes, encodeLongKey(section.version()));
            }
            db.write(writeOptions, batch);
        } catch (RocksDBException e) {
            throw new IOException("Failed to commit " + sections.size() + " raw LOD sections", e);
        }
    }

    /** Receives the key and version of a stored section. */
    @FunctionalInterface
    public interface VersionConsumer {
        void accept(long sectionKey, long version);
    }

    /** Walks over the key and version of every stored section, without reading the voxel data. */
    public void forEachVersion(VersionConsumer consumer) throws IOException {
        ensureOpen();
        try (RocksIterator it = db.newIterator(hashesHandle)) {
            for (it.seekToFirst(); it.isValid(); it.next()) {
                consumer.accept(decodeLongKey(it.key()), decodeLongKey(it.value()));
            }
            it.status();
        } catch (RocksDBException e) {
            throw new IOException("Failed to list the stored LOD sections", e);
        }
    }

    /**
     * O(1) lookup of a stored section's XXHash64 version without decompressing voxel data.
     */
    public OptionalLong getSectionHash(long sectionKey) throws IOException {
        ensureOpen();
        try {
            byte[] val = db.get(hashesHandle, encodeLongKey(sectionKey));
            if (val == null || val.length != Long.BYTES) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(decodeLongKey(val));
        } catch (RocksDBException e) {
            throw new IOException("Failed to read hash for " + SectionKey.format(sectionKey), e);
        }
    }

    public Map<Long, Long> getSectionHashes(Collection<Long> keys) throws IOException {
        ensureOpen();
        Map<Long, Long> result = new HashMap<>(keys.size());
        for (long key : keys) {
            OptionalLong h = getSectionHash(key);
            if (h.isPresent()) {
                result.put(key, h.getAsLong());
            }
        }
        return result;
    }

    public void deleteSection(long sectionKey) throws IOException {
        ensureOpen();
        byte[] keyBytes = encodeLongKey(sectionKey);
        try (WriteBatch batch = new WriteBatch()) {
            batch.delete(lodHandles[SectionKey.level(sectionKey)], keyBytes);
            batch.delete(hashesHandle, keyBytes);
            db.write(writeOptions, batch);
        } catch (RocksDBException e) {
            throw new IOException("Failed to delete section " + SectionKey.format(sectionKey), e);
        }
    }

    public void putMetadata(String key, String value) throws IOException {
        ensureOpen();
        try {
            db.put(metaHandle, key.getBytes(StandardCharsets.UTF_8), value.getBytes(StandardCharsets.UTF_8));
        } catch (RocksDBException e) {
            throw new IOException("Failed to store metadata " + key, e);
        }
    }

    public Optional<String> getMetadata(String key) throws IOException {
        ensureOpen();
        try {
            byte[] val = db.get(metaHandle, key.getBytes(StandardCharsets.UTF_8));
            return val == null ? Optional.empty() : Optional.of(new String(val, StandardCharsets.UTF_8));
        } catch (RocksDBException e) {
            throw new IOException("Failed to read metadata " + key, e);
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("RocksDbSectionStore is already closed: " + dbPath);
        }
    }

    private static byte[] encodeLongKey(long value) {
        return ByteBuffer.allocate(Long.BYTES).order(ByteOrder.BIG_ENDIAN).putLong(value).array();
    }

    private static long decodeLongKey(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).getLong();
    }

    private void closeResourcesOnFailure() {
        for (ColumnFamilyHandle h : cfHandles) {
            h.close();
        }
        for (ColumnFamilyOptions o : cfOptionsList) {
            o.close();
        }
        dbOptions.close();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        writeOptions.close();
        for (ColumnFamilyHandle h : cfHandles) {
            h.close();
        }
        db.close();
        for (ColumnFamilyOptions o : cfOptionsList) {
            o.close();
        }
        dbOptions.close();
    }
}
