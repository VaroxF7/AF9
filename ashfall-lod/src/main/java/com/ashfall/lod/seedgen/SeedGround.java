package com.ashfall.lod.seedgen;

import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.ConcurrentHashMap;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.ticks.ProtoChunkTicks;

/** The bare terrain of one chunk before any feature was placed, kept for the neighbouring tiles that need it too. */
final class SeedGround {

    private final LevelChunkSection[] sections;
    private final Map<Heightmap.Types, long[]> heightmaps = new EnumMap<>(Heightmap.Types.class);
    private final Map<Structure, LongSet> references = new HashMap<>();
    private final Map<Integer, ShortList> postProcessing = new HashMap<>();
    private final Map<BlockPos, CompoundTag> blockEntities;

    private SeedGround(ProtoChunk chunk) {
        sections = copy(chunk.getSections());
        chunk.getHeightmaps().forEach(e -> heightmaps.put(e.getKey(), e.getValue().getRawData().clone()));
        chunk.getAllReferences().forEach((structure, starts) -> references.put(structure, new LongOpenHashSet(starts)));
        ShortList[] marked = chunk.getPostProcessing();
        for (int i = 0; i < marked.length; i++) {
            if (marked[i] != null && !marked[i].isEmpty()) {
                postProcessing.put(i, marked[i]);
            }
        }
        blockEntities = new HashMap<>(chunk.getBlockEntityNbts());
    }

    /** Returns null for a chunk that holds something a copy would lose. */
    static SeedGround of(ProtoChunk chunk) {
        return chunk.getBlockEntities().isEmpty() && !chunk.hasAttachments() ? new SeedGround(chunk) : null;
    }

    private static LevelChunkSection[] copy(LevelChunkSection[] from) {
        LevelChunkSection[] to = new LevelChunkSection[from.length];
        for (int i = 0; i < from.length; i++) {
            to[i] = from[i].copy();
        }
        return to;
    }

    /** @param last nobody needs this ground afterwards, so the blocks are handed over instead of copied */
    ProtoChunk toChunk(ServerLevel level, ChunkPos pos, boolean last) {
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, last ? sections : copy(sections), new ProtoChunkTicks<>(), new ProtoChunkTicks<>(),
                level, level.palettedContainerFactory(), null);
        heightmaps.forEach(chunk::setHeightmap);
        Map<Structure, LongSet> ownReferences = new HashMap<>();
        references.forEach((structure, starts) -> ownReferences.put(structure, new LongOpenHashSet(starts)));
        chunk.setAllReferences(ownReferences);
        postProcessing.forEach((section, marked) -> chunk.addPackedPostProcess(marked, section));
        blockEntities.values().forEach(tag -> chunk.setBlockEntityNbt(tag.copy()));
        chunk.setPersistedStatus(ChunkStatus.TERRAIN);
        return chunk;
    }

    /**
     * Shares grounds between the tiles of one {@linkplain #BLOCK block of tiles}. Whoever asks first for a chunk builds it, everybody else gets
     * a copy; after the last tile that can need it the ground is dropped.
     */
    static final class Store {

        /** Tiles per side of the areas in which grounds are shared. */
        static final int BLOCK = 4;

        static final class Entry {
            final CompletableFuture<SeedGround> ground = new CompletableFuture<>();
            private int uses;
        }

        private final int limit = (int) Math.clamp(Runtime.getRuntime().maxMemory() / 16 / 60_000, 512, 4096);
        private final LinkedHashMap<Long, Entry> entries = new LinkedHashMap<>(256, 0.75f, true);

        /** One bit per chunk where no structure starts, for squares of 32 x 32 chunks: every tile asks 10 chunks around itself. */
        private final Map<Long, AtomicIntegerArray> noStarts = new ConcurrentHashMap<>();

        boolean hasNoStarts(int chunkX, int chunkZ) {
            AtomicIntegerArray square = noStarts.get(ChunkPos.pack(chunkX >> 5, chunkZ >> 5));
            return square != null && (square.get(chunkZ & 31) >> (chunkX & 31) & 1) != 0;
        }

        void setNoStarts(int chunkX, int chunkZ) {
            noStarts.computeIfAbsent(ChunkPos.pack(chunkX >> 5, chunkZ >> 5), k -> new AtomicIntegerArray(32))
                    .accumulateAndGet(chunkZ & 31, 1 << (chunkX & 31), (row, bit) -> row | bit);
        }

        /** How many tiles of the block that this tile belongs to need the ground of this chunk. */
        private static int users(int chunkX, int chunkZ, int tileX, int tileZ, int margin) {
            return axis(chunkX, tileX, margin) * axis(chunkZ, tileZ, margin);
        }

        private static int axis(int chunk, int tile, int margin) {
            int first = Math.floorDiv(tile, BLOCK) * BLOCK;
            int users = 0;
            for (int t = first; t < first + BLOCK; t++) {
                if (chunk >= t * SeedTile.SIZE - margin && chunk < t * SeedTile.SIZE + SeedTile.SIZE + margin) {
                    users++;
                }
            }
            return users;
        }

        private static long key(int chunkX, int chunkZ, int tileX, int tileZ) {
            // Chunks on the border of two blocks are kept apart per block, so that the number of users stays right.
            int side = (Math.floorDiv(tileX, BLOCK) & 1) | (Math.floorDiv(tileZ, BLOCK) & 1) << 1;
            return ChunkPos.pack(chunkX, chunkZ) * 4 + side;
        }

        /**
         * Reserves a ground.
         *
         * @param mine set to true if the caller has to build this ground and complete the entry
         * @return null if no other tile needs this chunk
         */
        synchronized Entry reserve(int chunkX, int chunkZ, int tileX, int tileZ, int margin, boolean[] mine) {
            long key = key(chunkX, chunkZ, tileX, tileZ);
            Entry entry = entries.get(key);
            mine[0] = entry == null;
            if (entry == null) {
                int users = users(chunkX, chunkZ, tileX, tileZ, margin);
                if (users <= 1) {
                    return null;
                }
                entry = new Entry();
                entry.uses = users - 1;
                entries.put(key, entry);
                if (entries.size() > limit) {
                    var oldest = entries.values().iterator();
                    oldest.next();
                    oldest.remove();
                }
            }
            return entry;
        }

        /** True if only the caller still needs this ground, and nobody else is copying it. */
        synchronized boolean isLastUse(Entry entry) {
            return entry.uses <= 1;
        }

        /** Counts one use, after the ground was copied. */
        synchronized void used(Entry entry, int chunkX, int chunkZ, int tileX, int tileZ) {
            if (--entry.uses <= 0) {
                entries.remove(key(chunkX, chunkZ, tileX, tileZ), entry);
            }
        }

        synchronized void drop(Entry entry, int chunkX, int chunkZ, int tileX, int tileZ) {
            entries.remove(key(chunkX, chunkZ, tileX, tileZ), entry);
        }
    }
}
