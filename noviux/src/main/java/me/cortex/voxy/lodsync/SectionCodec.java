package me.cortex.voxy.lodsync;

import com.github.luben.zstd.Zstd;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import me.cortex.voxy.common.util.MemoryBuffer;
import me.cortex.voxy.common.util.UnsafeUtil;
import me.cortex.voxy.common.world.SaveLoadSystem3;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.other.Mapper;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * A LOD section as it travels between server and client: Voxy's own section format (key, metadata, 32768 palette indices, palette of mapping
 * ids) compressed with zstd, plus which block state and biome ids its palette uses, so the receiver can translate them into its own ids
 * (the two sides number block states and biomes in the order they first met them).
 */
public final class SectionCodec {
    private SectionCodec() {}

    private static final int HEADER = 16;
    private static final int INDICES = WorldSection.SECTION_VOLUME * 2;
    /** largest valid raw section: header, indices and a palette of up to 65535 entries */
    public static final int MAX_RAW = HEADER + INDICES + 65535 * 8;

    public record Encoded(long id, byte[] data, int rawSize, int[] blockIds, int[] biomeIds) {}

    /** the section as stored in this engine, null when the engine has none there */
    public static @Nullable Encoded read(WorldEngine engine, long id) {
        WorldSection section = engine.acquireIfExists(id);
        if (section == null) return null;
        byte[] raw;
        try {
            MemoryBuffer buffer = SaveLoadSystem3.serialize(section);
            raw = new byte[(int) buffer.size];
            UnsafeUtil.memcpy(buffer.address, raw.length, raw);
        } finally {
            section.release();
        }
        IntOpenHashSet blocks = new IntOpenHashSet(), biomes = new IntOpenHashSet();
        ByteBuffer view = ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder());
        int lutSize = (int) (view.getLong(8) & 0xFFFF);
        for (int i = 0; i < lutSize; i++) {
            long value = view.getLong(HEADER + INDICES + i * 8);
            blocks.add(Mapper.getBlockId(value));
            biomes.add(Mapper.getBiomeId(value));
        }
        return new Encoded(id, Zstd.compress(raw, 3), raw.length, blocks.toIntArray(), biomes.toIntArray());
    }

    /**
     * Writes a received section into the engine, its ids translated through the maps (index = sender's id, value = this side's id). Returns false
     * when the data is not a valid section for that position or uses ids the maps do not cover; nothing is written then.
     */
    public static boolean write(WorldEngine engine, long id, byte[] data, int rawSize, int[] blockMap, int[] biomeMap) {
        if (rawSize < HEADER + INDICES || rawSize > MAX_RAW) return false;
        int lvl = WorldEngine.getLevel(id);
        if (lvl < 0 || lvl > WorldEngine.MAX_LOD_LAYER) return false;
        byte[] raw;
        try {
            raw = Zstd.decompress(data, rawSize);
        } catch (RuntimeException e) {
            return false;
        }
        if (raw.length != rawSize) return false;
        ByteBuffer view = ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder());
        if (view.getLong(0) != id) return false;
        int lutSize = (int) (view.getLong(8) & 0xFFFF);
        if (lutSize == 0 || rawSize != HEADER + INDICES + lutSize * 8) return false;
        for (int i = 0; i < lutSize; i++) {
            long value = view.getLong(HEADER + INDICES + i * 8);
            int block = Mapper.getBlockId(value), biome = Mapper.getBiomeId(value);
            if (block < 0 || block >= blockMap.length || blockMap[block] < 0) return false;
            if (biome < 0 || biome >= biomeMap.length || biomeMap[biome] < 0) return false;
        }
        for (int i = 0; i < WorldSection.SECTION_VOLUME; i++) {
            if (Short.toUnsignedInt(view.getShort(HEADER + i * 2)) >= lutSize) return false;
        }

        MemoryBuffer use = new MemoryBuffer(rawSize);
        try {
            UnsafeUtil.memcpy(raw, use.address);
            // remap rewrites the buffer in place; when ids changed it hands back a shorter view that now owns the memory
            MemoryBuffer remapped = SaveLoadSystem3.remap(use, blockMap, biomeMap);
            if (remapped != null) use = remapped;
            WorldSection section = engine.acquire(id);
            try {
                if (!SaveLoadSystem3.deserialize(section, use)) return false;
                // a finest-level section says itself whether it has blocks (from its block count, not from what the sender wrote)
                if (section.lvl == 0) section.updateLvl0State();
                // a coarser section claims only the children this store really has: the sender's bits name children that may not have
                // arrived here yet, and the renderer then went down to a level it had no data for and drew nothing (holes, and a flood of
                // "existence mask of 0" warnings). A child that arrives later sets its bit itself (propagateUp).
                else section._unsafeSetNonEmptyChildren(localChildren(engine, section));
                engine.markDirty(section, WorldEngine.DEFAULT_UPDATE_FLAGS, 0x3F);
                propagateUp(engine, section);
            } finally {
                section.release();
            }
            return true;
        } finally {
            use.free();
        }
    }

    private static byte localChildren(WorldEngine engine, WorldSection section) {
        int mask = 0;
        for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 2; dy++) for (int dz = 0; dz < 2; dz++) {
            int cx = section.x * 2 + dx, cy = section.y * 2 + dy, cz = section.z * 2 + dz;
            WorldSection child = engine.acquireIfExists(section.lvl - 1, cx, cy, cz);
            if (child == null) continue;
            try {
                if (child.getNonEmptyChildren() != 0) mask |= 1 << WorldSection.getChildIndex(cx, cy, cz);
            } finally {
                child.release();
            }
        }
        return (byte) mask;
    }

    /** the parents' "which children have something" bits follow the new section, as Voxy's own updater does */
    private static void propagateUp(WorldEngine engine, WorldSection child) {
        WorldSection current = child;
        boolean ownsCurrent = false;
        try {
            while (current.lvl < WorldEngine.MAX_LOD_LAYER) {
                WorldSection parent = engine.acquire(current.lvl + 1, current.x >> 1, current.y >> 1, current.z >> 1);
                int change = parent.updateEmptyChildState(current);
                if (ownsCurrent) current.release();
                current = parent;
                ownsCurrent = true;
                if (change == 0) break;
                engine.markDirty(parent, WorldEngine.UPDATE_TYPE_CHILD_EXISTENCE_BIT, 0);
                if (change != 2) break;
            }
        } finally {
            if (ownsCurrent) current.release();
        }
    }

    /** region key: the 512 x 512 block column a section lies in (one level 4 section across), independent of height and level */
    public static long regionOf(long id) {
        int lvl = WorldEngine.getLevel(id);
        int shift = WorldEngine.MAX_LOD_LAYER - lvl;
        return regionKey(WorldEngine.getX(id) >> shift, WorldEngine.getZ(id) >> shift);
    }

    public static long regionKey(int rx, int rz) {
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    public static int regionX(long key) {
        return (int) (key >> 32);
    }

    public static int regionZ(long key) {
        return (int) key;
    }

    /** distance in blocks from (bx, bz) to the nearest point of the section's column */
    public static double blockDistance(long id, double bx, double bz) {
        int lvl = WorldEngine.getLevel(id);
        int size = 32 << lvl;
        double minX = (double) WorldEngine.getX(id) * size, minZ = (double) WorldEngine.getZ(id) * size;
        double dx = Math.max(0, Math.max(minX - bx, bx - (minX + size)));
        double dz = Math.max(0, Math.max(minZ - bz, bz - (minZ + size)));
        return Math.sqrt(dx * dx + dz * dz);
    }
}
