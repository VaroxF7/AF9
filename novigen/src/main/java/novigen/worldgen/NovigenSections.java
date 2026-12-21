package novigen.worldgen;

import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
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
public final class NovigenSections {

    /** A level that can hand out its chunks, for levels that are not a world generation region (tests). */
    public interface Source {
        ChunkAccess chunkAt(int chunkX, int chunkZ);
    }

    private static final byte UNKNOWN = 0, MAY = 1, NONE = 2;

    private final WorldGenLevel level;
    private final Predicate<BlockState> wanted;
    private final Long2ObjectOpenHashMap<Chunk> chunks = new Long2ObjectOpenHashMap<>();

    private record Chunk(ChunkAccess access, byte[] sections) {}

    NovigenSections(WorldGenLevel level, Predicate<BlockState> wanted) {
        this.level = level;
        this.wanted = wanted;
    }

    /** False when no block of the section holding (x, y, z) is wanted. True when one may be, or when the section cannot be looked at. */
    boolean mayHold(int x, int y, int z) {
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        long key = ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
        Chunk chunk = this.chunks.get(key);
        if (chunk == null) {
            ChunkAccess access = chunk(chunkX, chunkZ);
            chunk = new Chunk(access, access == null ? null : new byte[access.getSections().length]);
            this.chunks.put(key, chunk);
        }
        if (chunk.access() == null) return true;
        int index = (y >> 4) - (chunk.access().getMinBuildHeight() >> 4);
        byte[] known = chunk.sections();
        if (index < 0 || index >= known.length) return true;
        if (known[index] == UNKNOWN) {
            LevelChunkSection section = chunk.access().getSection(index);
            known[index] = section.maybeHas(this.wanted) ? MAY : NONE;
        }
        return known[index] == MAY;
    }

    private ChunkAccess chunk(int chunkX, int chunkZ) {
        return chunkAt(this.level, chunkX, chunkZ);
    }

    /** The chunk of a world generation region (or of a test level that is a {@link Source}), null when the level cannot hand it out. */
    static ChunkAccess chunkAt(WorldGenLevel level, int chunkX, int chunkZ) {
        if (level instanceof WorldGenRegion region) {
            return region.hasChunk(chunkX, chunkZ) ? region.getChunk(chunkX, chunkZ) : null;
        }
        return level instanceof Source source ? source.chunkAt(chunkX, chunkZ) : null;
    }
}
