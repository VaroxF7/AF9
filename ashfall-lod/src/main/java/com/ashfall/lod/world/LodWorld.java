package com.ashfall.lod.world;

import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.storage.RocksDbSectionStore;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * All LOD voxels of one dimension: a pyramid of five detail levels in memory and in a database on disk.
 *
 * <p>Purely a client-side picture of the world. It is filled from chunks that somebody hands to {@link #ingestChunk} and
 * never reads from or ticks a level. Every public method may be called from any thread.
 */
public final class LodWorld {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/world");
    /** Highest number of 32-block sections above each other (2048 blocks). */
    private static final int MAX_SECTIONS_Y = 64;
    private static final long STORED_HAS_BLOCKS = 1L;

    /** Told when voxels changed. Runs on whichever thread made the change. */
    @FunctionalInterface
    public interface ChangeListener {
        /** The meshes of this column (a stack of sections of one level) are out of date. */
        void columnChanged(int level, int x, int z);
    }

    /** Which sections of a column exist, one bit per section from the bottom of the world. */
    private static final class Column {
        long stored;
        long blocks;
    }

    private static final class Scratch {
        final long[] voxels = new long[LodSection.VOLUME];
        final long[] merged = new long[LodSection.VOLUME / 8];
        final long[] eight = new long[8];
        final long[] quarter = new long[16 * 32 * 16];
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private final String dimensionId;
    private final int minY;
    private final boolean skyLight;
    private final RocksDbSectionStore store;
    private final LodPalette palette;
    private final ChunkLedger ledger;
    private final LodWorkers workers;
    private final long memoryLimit;

    private final Map<Long, LodSection> sections = new ConcurrentHashMap<>();
    @SuppressWarnings("unchecked")
    private final Map<Long, Column>[] columns = new Map[SectionKey.NUM_LEVELS];
    private final Set<Long> waitingMips = ConcurrentHashMap.newKeySet();
    private final AtomicLong clock = new AtomicLong();
    /** Held for reading while the database is used, for writing while it closes. */
    private final ReadWriteLock life = new ReentrantReadWriteLock();
    private volatile boolean closed;
    private volatile ChangeListener listener = (level, x, z) -> {};

    LodWorld(String dimensionId, int minY, boolean skyLight, Path directory, int writeBufferMb,
            LodWorkers workers, long memoryLimit) throws IOException {
        this.dimensionId = dimensionId;
        this.minY = minY;
        this.skyLight = skyLight;
        this.workers = workers;
        this.memoryLimit = memoryLimit;
        for (int level = 0; level < columns.length; level++) {
            columns[level] = new ConcurrentHashMap<>();
        }
        this.store = new RocksDbSectionStore(directory, writeBufferMb);
        try {
            this.palette = new LodPalette(store);
            this.ledger = new ChunkLedger(store);
            store.forEachVersion((key, version) -> noteSection(key, (version & STORED_HAS_BLOCKS) != 0));
        } catch (IOException | RuntimeException e) {
            store.close();
            throw e;
        }
    }

    public String dimensionId() {
        return dimensionId;
    }

    public LodPalette palette() {
        return palette;
    }

    public boolean hasSkyLight() {
        return skyLight;
    }

    public void setListener(ChangeListener listener) {
        this.listener = listener;
    }

    /** @return whether a chunk that came from the server is stored here */
    public boolean hasRealChunk(int chunkX, int chunkZ) {
        return !closed && ledger.isReal(chunkX, chunkZ);
    }

    /** @return whether a chunk is stored here, no matter if it came from the server or from the seed */
    public boolean hasChunk(int chunkX, int chunkZ) {
        return !closed && ledger.isKnown(chunkX, chunkZ);
    }

    /** Says which land SeedGen builds now. Its chunks of any other version count as missing and are replaced one by one. */
    public void setSeedVersion(long version) {
        ledger.setSeedVersion(version);
    }

    /** @return the number of background steps that still wait, to slow down whoever feeds chunks */
    public int pendingWork() {
        return workers.dataWaiting();
    }

    // --- filling ------------------------------------------------------------------------------------------------

    /**
     * Turns a chunk into LOD voxels on the calling thread and stores them.
     *
     * @param light    light at every block that is not a full cube
     * @param fromSeed the chunk was generated from the seed; it never replaces a chunk that came from the server
     * @return whether the chunk was taken
     */
    public boolean ingestChunk(ChunkAccess chunk, LightSource light, boolean fromSeed) {
        LevelChunkSection[] chunkSections = chunk.getSections();
        BlockSource[] blocks = new BlockSource[chunkSections.length];
        BiomeSource[] biomes = new BiomeSource[chunkSections.length];
        for (int i = 0; i < chunkSections.length; i++) {
            LevelChunkSection section = chunkSections[i];
            blocks[i] = section.hasOnlyAir() ? null : section::getBlockState;
            biomes[i] = section.getBiomes()::get;
        }
        return ingest(chunk.getPos().x(), chunk.getPos().z(), chunk.getMinY(), blocks, biomes, light, fromSeed);
    }

    /** Blocks of one 16x16x16 chunk section. */
    @FunctionalInterface
    interface BlockSource {
        BlockState get(int x, int y, int z);
    }

    /** Biomes of one chunk section, in steps of four blocks. */
    @FunctionalInterface
    interface BiomeSource {
        Holder<Biome> get(int quartX, int quartY, int quartZ);
    }

    /** @param blocks one source per chunk section from {@code chunkMinY} up, {@code null} for a section of air */
    boolean ingest(int chunkX, int chunkZ, int chunkMinY, BlockSource[] blocks, BiomeSource[] biomes, LightSource light,
            boolean fromSeed) {
        life.readLock().lock();
        try {
            if (closed || fromSeed && ledger.isReal(chunkX, chunkZ)) {
                return false;
            }
            Scratch scratch = SCRATCH.get();
            int bottom = Math.floorDiv(chunkMinY, 32);
            int top = Math.floorDiv(chunkMinY + blocks.length * 16 - 1, 32);
            boolean changed = false;
            // From the top down, also for the coarser levels that follow in this order: while half of a chunk is done, one
            // sees its surface and not its caves.
            for (int sectionY = top; sectionY >= bottom; sectionY--) {
                if (sectionY < baseSectionY(0) || sectionY >= baseSectionY(0) + MAX_SECTIONS_Y) {
                    continue;
                }
                boolean open = voxelize(chunkX, chunkZ, sectionY, chunkMinY, blocks, biomes, light, scratch.quarter);
                changed |= storeQuarter(chunkX, chunkZ, sectionY, scratch.quarter, open);
            }
            ledger.mark(chunkX, chunkZ, fromSeed);
            if (changed) {
                int x = chunkX >> 1;
                int z = chunkZ >> 1;
                listener.columnChanged(0, x, z);
                listener.columnChanged(0, (chunkX & 1) == 0 ? x - 1 : x + 1, z);
                listener.columnChanged(0, x, (chunkZ & 1) == 0 ? z - 1 : z + 1);
                listener.columnChanged(0, (chunkX & 1) == 0 ? x - 1 : x + 1, (chunkZ & 1) == 0 ? z - 1 : z + 1);
            }
            return true;
        } finally {
            life.readLock().unlock();
        }
    }

    /** @return whether the whole quarter is open air under full daylight */
    private boolean voxelize(int chunkX, int chunkZ, int sectionY, int chunkMinY, BlockSource[] blocks, BiomeSource[] biomes,
            LightSource light, long[] out) {
        int originX = chunkX << 4;
        int originZ = chunkZ << 4;
        int originY = sectionY << 5;
        int[] biomeIds = new int[16];
        BlockState lastState = null;
        int lastModel = 0;
        byte lastKind = VoxelKind.AIR;
        long any = 0;
        int i = 0;
        for (int y = 0; y < 32; y++) {
            int worldY = originY + y;
            int slot = worldY - chunkMinY >> 4;
            boolean inside = slot >= 0 && slot < blocks.length;
            BlockSource source = inside ? blocks[slot] : null;
            int localY = worldY - chunkMinY & 15;
            if (source != null && (localY & 3) == 0) {
                for (int b = 0; b < 16; b++) {
                    biomeIds[b] = palette.biomeId(biomes[slot].get(b & 3, localY >> 2, b >> 2));
                }
            }
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++, i++) {
                    int model = 0;
                    byte kind = VoxelKind.AIR;
                    if (source != null) {
                        BlockState state = source.get(x, localY, z);
                        if (state != lastState) {
                            lastState = state;
                            lastModel = palette.modelId(state);
                            lastKind = palette.kind(lastModel);
                        }
                        model = lastModel;
                        kind = lastKind;
                    }
                    long voxel;
                    if (kind == VoxelKind.OPAQUE) {
                        voxel = LodVoxel.opaque(model, biomeIds[(z >> 2) << 2 | x >> 2]);
                    } else {
                        int packed = inside ? light.light(originX + x, worldY, originZ + z) : 15 << 4;
                        int sky = skyLight ? packed >> 4 & 15 : 15;
                        voxel = model == 0
                                ? LodVoxel.air(packed & 15, sky)
                                : LodVoxel.lit(model, biomeIds[(z >> 2) << 2 | x >> 2], packed & 15, sky);
                    }
                    out[i] = voxel;
                    any |= voxel;
                }
            }
        }
        return any == 0;
    }

    private boolean storeQuarter(int chunkX, int chunkZ, int sectionY, long[] voxels, boolean open) {
        long key = SectionKey.pack(0, chunkX >> 1, sectionY, chunkZ >> 1);
        if (open && !exists(key)) {
            return false;
        }
        int offsetX = (chunkX & 1) << 4;
        int offsetZ = (chunkZ & 1) << 4;
        boolean changed = false;
        LodSection section = lockSection(key, true);
        try {
            int i = 0;
            for (int y = 0; y < 32; y++) {
                for (int z = 0; z < 16; z++) {
                    int row = LodSection.index(offsetX, y, offsetZ + z);
                    for (int x = 0; x < 16; x++) {
                        changed |= section.set(row + x, voxels[i++]);
                    }
                }
            }
            if (changed) {
                noteSection(key, section.hasBlocks());
            }
        } finally {
            section.lock.unlock();
        }
        if (changed) {
            queueMip(key);
        }
        return changed;
    }

    private void queueMip(long child) {
        if (waitingMips.add(child)) {
            workers.submitData(() -> updateParent(child));
        }
    }

    private void updateParent(long childKey) {
        life.readLock().lock();
        try {
            // Whatever still waits when the world closes is finished by close().
            if (!closed && waitingMips.remove(childKey)) {
                mergeUp(childKey);
            }
        } finally {
            life.readLock().unlock();
        }
    }

    /** Merges a section into its eighth of the parent and passes the change on. */
    private void mergeUp(long childKey) {
        Scratch scratch = SCRATCH.get();
        long parentKey = SectionKey.parent(childKey);
        int offsetX = (SectionKey.x(childKey) & 1) << 4;
        int offsetY = (SectionKey.y(childKey) & 1) << 4;
        int offsetZ = (SectionKey.z(childKey) & 1) << 4;
        boolean changed = false;
        // The child stays locked until the parent is written, so an older version can never overwrite a newer one.
        LodSection child = lockSection(childKey, true);
        try {
            child.copyTo(scratch.voxels);
            VoxelMips.reduce(scratch.voxels, scratch.merged, palette, scratch.eight);
            LodSection parent = lockSection(parentKey, true);
            try {
                int i = 0;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        int row = LodSection.index(offsetX, offsetY + y, offsetZ + z);
                        for (int x = 0; x < 16; x++) {
                            changed |= parent.set(row + x, scratch.merged[i++]);
                        }
                    }
                }
                if (changed) {
                    noteSection(parentKey, parent.hasBlocks());
                }
            } finally {
                parent.lock.unlock();
            }
        } finally {
            child.lock.unlock();
        }
        if (!changed) {
            return;
        }
        int level = SectionKey.level(parentKey);
        int x = SectionKey.x(parentKey);
        int z = SectionKey.z(parentKey);
        listener.columnChanged(level, x, z);
        listener.columnChanged(level, offsetX == 0 ? x - 1 : x + 1, z);
        listener.columnChanged(level, x, offsetZ == 0 ? z - 1 : z + 1);
        listener.columnChanged(level, offsetX == 0 ? x - 1 : x + 1, offsetZ == 0 ? z - 1 : z + 1);
        if (SectionKey.hasParent(parentKey)) {
            queueMip(parentKey);
        }
    }

    // --- index --------------------------------------------------------------------------------------------------

    /** @return the lowest section of a level, in section coordinates of that level */
    public int baseSectionY(int level) {
        return Math.floorDiv(minY, 32) >> level;
    }

    private static long columnKey(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    private void noteSection(long key, boolean hasBlocks) {
        int level = SectionKey.level(key);
        int bit = SectionKey.y(key) - baseSectionY(level);
        if (bit < 0 || bit >= MAX_SECTIONS_Y) {
            return;
        }
        Column column = columns[level].computeIfAbsent(columnKey(SectionKey.x(key), SectionKey.z(key)), k -> new Column());
        synchronized (column) {
            column.stored |= 1L << bit;
            if (hasBlocks) {
                column.blocks |= 1L << bit;
            } else {
                column.blocks &= ~(1L << bit);
            }
        }
    }

    private boolean exists(long key) {
        int level = SectionKey.level(key);
        Column column = columns[level].get(columnKey(SectionKey.x(key), SectionKey.z(key)));
        if (column == null) {
            return false;
        }
        int bit = SectionKey.y(key) - baseSectionY(level);
        if (bit < 0 || bit >= MAX_SECTIONS_Y) {
            return false;
        }
        synchronized (column) {
            return (column.stored >>> bit & 1L) != 0;
        }
    }

    /** @return the sections of a column that hold blocks, bit 0 is {@link #baseSectionY}; 0 when there is nothing */
    public long columnBlocks(int level, int x, int z) {
        Column column = columns[level].get(columnKey(x, z));
        if (column == null) {
            return 0;
        }
        synchronized (column) {
            return column.blocks;
        }
    }

    // --- memory and disk ----------------------------------------------------------------------------------------

    /** Returns the section with its lock held, or {@code null} if it does not exist and {@code create} is false. */
    private LodSection lockSection(long key, boolean create) {
        while (true) {
            LodSection section = sections.get(key);
            if (section == null) {
                boolean stored = exists(key);
                if (!stored && !create) {
                    return null;
                }
                section = sections.computeIfAbsent(key, k -> stored ? load(k) : new LodSection(k));
            }
            section.lock.lock();
            if (!section.evicted) {
                section.lastUse = clock.incrementAndGet();
                return section;
            }
            section.lock.unlock();
        }
    }

    private LodSection load(long key) {
        try {
            byte[] encoded = store.getEncodedSection(key).orElse(null);
            return encoded != null ? LodSection.decode(key, encoded) : new LodSection(key);
        } catch (IOException e) {
            LOGGER.warn("LOD section {} cannot be read, it is filled again when the area is visited", SectionKey.format(key), e);
            return new LodSection(key);
        }
    }

    /**
     * Copies a box of voxels into a larger array.
     *
     * @param out     receives the voxels, open air where the section does not exist
     * @param at      index of the first voxel in {@code out}
     * @param strideY distance between two layers in {@code out}
     * @param strideZ distance between two rows in {@code out}
     */
    public void copyBox(long key, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, long[] out, int at,
            int strideY, int strideZ) {
        life.readLock().lock();
        try {
            LodSection section = closed ? null : lockSection(key, false);
            try {
                for (int y = 0; y < sizeY; y++) {
                    for (int z = 0; z < sizeZ; z++) {
                        int row = LodSection.index(minX, minY + y, minZ + z);
                        int target = at + y * strideY + z * strideZ;
                        for (int x = 0; x < sizeX; x++) {
                            out[target + x] = section != null ? section.get(row + x) : LodVoxel.OPEN_AIR;
                        }
                    }
                }
            } finally {
                if (section != null) {
                    section.lock.unlock();
                }
            }
        } finally {
            life.readLock().unlock();
        }
    }

    /** Writes everything that changed, then drops the sections that were not used for the longest time. */
    void save() {
        life.readLock().lock();
        try {
            if (!closed) {
                write();
                evict();
            }
        } finally {
            life.readLock().unlock();
        }
    }

    private void write() {
        Map<String, String> chunkLists = ledger.takeChanges();
        List<RocksDbSectionStore.EncodedSection> batch = new ArrayList<>();
        try {
            for (LodSection section : sections.values()) {
                section.lock.lock();
                try {
                    if (!section.dirty) {
                        continue;
                    }
                    section.dirty = false;
                    batch.add(new RocksDbSectionStore.EncodedSection(section.key, section.encode(),
                            section.hasBlocks() ? STORED_HAS_BLOCKS : 0L));
                } finally {
                    section.lock.unlock();
                }
                if (batch.size() >= 256) {
                    store.putEncodedBatch(batch);
                    batch.clear();
                }
            }
            store.putEncodedBatch(batch);
            ledger.write(chunkLists);
        } catch (IOException e) {
            LOGGER.error("Cannot save the LOD of {}", dimensionId, e);
        }
    }

    private void evict() {
        long used = 0;
        List<LodSection> all = new ArrayList<>(sections.values());
        for (LodSection section : all) {
            used += section.memoryBytes();
        }
        if (used <= memoryLimit) {
            return;
        }
        record Aged(LodSection section, long lastUse) {}
        List<Aged> oldest = new ArrayList<>(all.size());
        for (LodSection section : all) {
            oldest.add(new Aged(section, section.lastUse));
        }
        oldest.sort(Comparator.comparingLong(Aged::lastUse));
        long target = memoryLimit * 3 / 4;
        for (Aged aged : oldest) {
            if (used <= target) {
                break;
            }
            LodSection section = aged.section;
            if (!section.lock.tryLock()) {
                continue;
            }
            try {
                if (!section.dirty) {
                    used -= section.memoryBytes();
                    section.evicted = true;
                    sections.remove(section.key);
                }
            } finally {
                section.lock.unlock();
            }
        }
    }

    /** Saves and closes the database. Waits for work that is using it. */
    void close() {
        listener = (level, x, z) -> {};
        closed = true;
        life.writeLock().lock();
        try {
            // Coarser levels that were still waiting are finished here, or they would stay out of date for good.
            for (int level = 0; level < SectionKey.LEVEL_MAX; level++) {
                for (Long key : List.copyOf(waitingMips)) {
                    if (SectionKey.level(key) == level && waitingMips.remove(key)) {
                        mergeUp(key);
                    }
                }
            }
            write();
            store.close();
            sections.clear();
        } finally {
            life.writeLock().unlock();
        }
    }
}
