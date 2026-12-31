package com.ashfall.terrain.worldgen;

import java.util.BitSet;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Which 16 block high chunk sections can hold a block a decoration pass acts on, read from the sections' palettes. The passes that look
 * through every column for leaves, trunks, vines, snow or cave air spend nearly all their reads in sections that hold none of it; those
 * heights are skipped. A "yes" can be wrong (a palette keeps blocks that are gone), a "no" cannot, so a pass finds exactly what it found
 * before. One instance is for one pass: it must not outlive a step that puts the wanted blocks into new sections.
 */
public final class TerraSections {

    /** A level that can hand out its chunks, for levels that are not a world generation region (tests). */
    public interface Source {
        ChunkAccess chunkAt(int chunkX, int chunkZ);
    }

    /** what {@link #up} answers when nothing of the kind is left above */
    static final int NONE_ABOVE = Integer.MAX_VALUE;
    /** what {@link #down} answers when nothing of the kind is left below */
    static final int NONE_BELOW = Integer.MIN_VALUE;

    private final WorldGenLevel level;
    private final Predicate<BlockState> wanted;
    private final Long2ObjectOpenHashMap<Chunk> chunks = new Long2ObjectOpenHashMap<>();
    private long lastKey;
    private Chunk last;

    /** @param sections the sections that may hold a wanted block, counted from the bottom of the world */
    private record Chunk(ChunkAccess access, int minSection, int count, BitSet sections) {}

    TerraSections(WorldGenLevel level, Predicate<BlockState> wanted) {
        this.level = level;
        this.wanted = wanted;
    }

    private Chunk at(int x, int z) {
        long key = ((long) (x >> 4) << 32) ^ (z >> 4 & 0xFFFFFFFFL);
        Chunk chunk = this.last;
        if (chunk != null && key == this.lastKey) return chunk;
        chunk = this.chunks.get(key);
        if (chunk == null) {
            chunk = this.look(x >> 4, z >> 4);
            this.chunks.put(key, chunk);
        }
        this.lastKey = key;
        this.last = chunk;
        return chunk;
    }

    private Chunk look(int chunkX, int chunkZ) {
        ChunkAccess access = chunkAt(this.level, chunkX, chunkZ);
        if (access == null) return new Chunk(null, 0, 0, null);
        LevelChunkSection[] sections = access.getSections();
        BitSet may = new BitSet(sections.length);
        for (int i = 0; i < sections.length; i++) {
            if (sections[i].maybeHas(this.wanted)) may.set(i);
        }
        return new Chunk(access, access.getMinBuildHeight() >> 4, sections.length, may);
    }

    /** A test of block states that remembers its last answer: most blocks a pass reads are the same as the one before. One instance is for one thread. */
    static Predicate<BlockState> remembering(Predicate<BlockState> test) {
        return new Predicate<>() {
            private final Reference2BooleanOpenHashMap<BlockState> known = new Reference2BooleanOpenHashMap<>();
            private BlockState last;
            private boolean answer;

            @Override
            public boolean test(BlockState state) {
                if (state == this.last) return this.answer;
                this.last = state;
                return this.answer = this.known.computeIfAbsent(state, (BlockState s) -> test.test(s));
            }
        };
    }

    /** The section that holds a block, null when it cannot be handed out; reading its blocks one after the other spares the way through the level. */
    LevelChunkSection section(int x, int y, int z) {
        Chunk chunk = this.at(x, z);
        if (chunk.access == null) return null;
        int index = (y >> 4) - chunk.minSection;
        return index < 0 || index >= chunk.count ? null : chunk.access.getSection(index);
    }

    /** False when no block of the section holding (x, y, z) is wanted. True when one may be, or when the section cannot be looked at. */
    boolean mayHold(int x, int y, int z) {
        Chunk chunk = this.at(x, z);
        if (chunk.access == null) return true;
        int index = (y >> 4) - chunk.minSection;
        return index < 0 || index >= chunk.count || chunk.sections.get(index);
    }

    /** The lowest height from {@code y} on upwards that lies in a section that may hold a wanted block, {@link #NONE_ABOVE} when there is none. */
    int up(int x, int y, int z) {
        Chunk chunk = this.at(x, z);
        if (chunk.access == null) return y;
        int index = (y >> 4) - chunk.minSection;
        if (index < 0) return y;
        int next = chunk.sections.nextSetBit(index);
        return next < 0 ? NONE_ABOVE : next == index ? y : next + chunk.minSection << 4;
    }

    /** The highest height from {@code y} on downwards that lies in a section that may hold a wanted block, {@link #NONE_BELOW} when there is none. */
    int down(int x, int y, int z) {
        Chunk chunk = this.at(x, z);
        if (chunk.access == null) return y;
        int index = (y >> 4) - chunk.minSection;
        if (index >= chunk.count) return y;
        if (index < 0) return NONE_BELOW;
        int next = chunk.sections.previousSetBit(index);
        return next < 0 ? NONE_BELOW : next == index ? y : (next + chunk.minSection << 4) + 15;
    }

    /** The block at {@code pos}, without the level looking its chunk up again. */
    BlockState get(BlockPos pos) {
        Chunk chunk = this.at(pos.getX(), pos.getZ());
        return chunk.access == null ? this.level.getBlockState(pos) : chunk.access.getBlockState(pos);
    }

    /** The chunk of a world generation region (or of a test level that is a {@link Source}), null when the level cannot hand it out. */
    static ChunkAccess chunkAt(WorldGenLevel level, int chunkX, int chunkZ) {
        if (level instanceof WorldGenRegion region) {
            return region.hasChunk(chunkX, chunkZ) ? region.getChunk(chunkX, chunkZ) : null;
        }
        return level instanceof Source source ? source.chunkAt(chunkX, chunkZ) : null;
    }
}
