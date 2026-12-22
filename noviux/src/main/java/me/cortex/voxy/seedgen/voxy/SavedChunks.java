package me.cortex.voxy.seedgen.voxy;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;

/**
 * Tells from the saved files of a single player world which chunks really exist there: only those can have LODs made from the real chunk. The files are read, nothing
 * else; the server is not asked.
 */
final class SavedChunks {
    private static final int SECTOR = 4096;
    private final Path regions;

    SavedChunks(Path regions) {
        this.regions = regions;
    }

    /** the chunks of {@code asked} (a tile's mask, bit {@code z * 8 + x}) that are saved as finished chunks, and those that could not be read */
    long finished(int chunkX, int chunkZ, long asked) {
        long found = 0L;
        // a tile lies in one region file
        Path file = this.regions.resolve("r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca");
        if (!Files.isRegularFile(file)) return 0L;
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer header = ByteBuffer.allocate(SECTOR);
            readFully(channel, header, 0L);
            for (int bit = 0; bit < 64; bit++) {
                if ((asked >>> bit & 1L) == 0L) continue;
                int place = header.getInt(((chunkZ + (bit >> 3) & 31) << 5 | chunkX + (bit & 7) & 31) * 4);
                if (place != 0 && isFinished(channel, place >>> 8)) found |= 1L << bit;
            }
            return found;
        } catch (IOException | RuntimeException e) {
            return asked; // not known: whatever stands there is left alone
        }
    }

    private static boolean isFinished(FileChannel channel, int sector) {
        try {
            ByteBuffer head = ByteBuffer.allocate(5);
            readFully(channel, head, (long) sector * SECTOR);
            head.flip();
            int length = head.getInt();
            int version = head.get();
            if ((version & 128) != 0 || length <= 1 || length > 1 << 24) return true; // kept in a file of its own: a huge chunk, so a real one
            ByteBuffer body = ByteBuffer.allocate(length - 1);
            readFully(channel, body, (long) sector * SECTOR + 5L);
            RegionFileVersion packing = RegionFileVersion.fromId(version);
            if (packing == null) return true;
            CollectFields status = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
            try (InputStream in = packing.wrap(new ByteArrayInputStream(body.array(), 0, body.position())); DataInputStream data = new DataInputStream(new BufferedInputStream(in))) {
                NbtIo.parse(data, status);
            }
            if (!(status.getResult() instanceof CompoundTag tag) || !tag.contains("Status")) return true;
            String name = tag.getString("Status");
            return name.equals("minecraft:full") || name.equals("full");
        } catch (IOException | RuntimeException e) {
            return true;
        }
    }

    private static void readFully(FileChannel channel, ByteBuffer into, long at) throws IOException {
        while (into.hasRemaining()) {
            int read = channel.read(into, at + into.position());
            if (read < 0) return;
        }
    }
}
