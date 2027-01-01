package com.ashfall.lod.world;

import com.mojang.datafixers.DataFixer;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Fills a {@link LodWorld} from the region files of a saved world, for terrain that was explored before the LOD existed.
 *
 * <p>Only ever reads the files. The running game may write to them at the same time; a chunk that is caught in the middle
 * of that cannot be unpacked and is skipped.
 */
public final class SavedChunkImporter {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/import");
    private static final Pattern REGION_NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    private static final int SECTOR = 4096;
    private static final int CHUNKS_PER_REGION = 1024;
    private static final int EXTERNAL_FILE = 128;
    private static final int MOST_WAITING = 256;

    /** Numbers of a finished import. */
    public record Result(int taken, int known, int unfinished, int failed, boolean cancelled) {}

    private final LodWorld world;
    private final LodWorkers workers;
    private final PalettedContainerFactory containers;
    private final LevelHeightAccessor height;
    private final DataFixer fixer;
    private final Path regionDirectory;
    private final AtomicInteger waiting = new AtomicInteger();
    private final AtomicInteger taken = new AtomicInteger();
    private final AtomicInteger unfinished = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();
    private volatile int known;
    private volatile int regionsDone;
    private volatile int regions;
    private volatile boolean cancelled;

    public SavedChunkImporter(LodWorld world, LodWorkers workers, PalettedContainerFactory containers, LevelHeightAccessor height,
            DataFixer fixer, Path regionDirectory) {
        this.world = world;
        this.workers = workers;
        this.containers = containers;
        this.height = height;
        this.fixer = fixer;
        this.regionDirectory = regionDirectory;
    }

    /** @param finished called on the import thread */
    public void start(Consumer<Result> finished) {
        Thread thread = new Thread(() -> {
            try {
                run();
            } catch (IOException | RuntimeException e) {
                LOGGER.error("Import of {} stopped", regionDirectory, e);
                cancelled = true;
            }
            finished.accept(new Result(taken.get(), known, unfinished.get(), failed.get(), cancelled));
        }, "Ashfall LOD import");
        thread.setDaemon(true);
        thread.start();
    }

    public void cancel() {
        cancelled = true;
    }

    public String progress() {
        return regionsDone + " of " + regions + " region files, " + taken.get() + " chunks";
    }

    private void run() throws IOException {
        List<Path> files;
        try (Stream<Path> list = Files.list(regionDirectory)) {
            files = list.filter(file -> REGION_NAME.matcher(file.getFileName().toString()).matches()).sorted().toList();
        }
        regions = files.size();
        for (Path file : files) {
            if (stopped()) {
                break;
            }
            readRegion(file);
            regionsDone++;
        }
        while (waiting.get() > 0 && !stopped()) {
            pause();
        }
    }

    private boolean stopped() {
        cancelled |= LodWorldManager.active() != world;
        return cancelled;
    }

    private static void pause() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void readRegion(Path file) throws IOException {
        Matcher name = REGION_NAME.matcher(file.getFileName().toString());
        if (!name.matches()) {
            return;
        }
        int regionX = Integer.parseInt(name.group(1));
        int regionZ = Integer.parseInt(name.group(2));
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer header = ByteBuffer.allocate(SECTOR);
            if (!readFully(channel, header, 0)) {
                return;
            }
            for (int i = 0; i < CHUNKS_PER_REGION && !stopped(); i++) {
                int place = header.getInt(i * 4);
                int chunkX = (regionX << 5) + (i & 31);
                int chunkZ = (regionZ << 5) + (i >> 5);
                if (place == 0) {
                    continue;
                }
                if (world.hasRealChunk(chunkX, chunkZ)) {
                    known++;
                    continue;
                }
                ByteBuffer data = ByteBuffer.allocate((place & 0xFF) * SECTOR);
                readFully(channel, data, (long) (place >>> 8) * SECTOR);
                data.flip();
                while (waiting.get() >= MOST_WAITING && !stopped()) {
                    pause();
                }
                waiting.incrementAndGet();
                workers.submitData(() -> {
                    try {
                        take(data, file.resolveSibling("c." + chunkX + "." + chunkZ + ".mcc"), chunkX, chunkZ);
                    } catch (IOException | RuntimeException e) {
                        failed.incrementAndGet();
                        LOGGER.debug("Chunk {} {} cannot be read", chunkX, chunkZ, e);
                    } finally {
                        waiting.decrementAndGet();
                    }
                });
            }
        }
    }

    private static boolean readFully(FileChannel channel, ByteBuffer into, long position) throws IOException {
        while (into.hasRemaining()) {
            int read = channel.read(into, position + into.position());
            if (read < 0) {
                return false;
            }
        }
        return true;
    }

    private void take(ByteBuffer data, Path externalFile, int chunkX, int chunkZ) throws IOException {
        if (data.remaining() < 5) {
            throw new IOException("Empty chunk entry");
        }
        int length = data.getInt() - 1;
        int format = data.get() & 0xFF;
        byte[] packed;
        if ((format & EXTERNAL_FILE) != 0) {
            packed = Files.readAllBytes(externalFile);
        } else {
            if (length < 0 || length > data.remaining()) {
                throw new IOException("Damaged chunk entry");
            }
            packed = new byte[length];
            data.get(packed);
        }
        RegionFileVersion version = RegionFileVersion.fromId(format & ~EXTERNAL_FILE);
        if (version == null) {
            throw new IOException("Unknown compression " + format);
        }
        CompoundTag tag;
        try (InputStream in = version.wrap(new ByteArrayInputStream(packed)); DataInputStream input = new DataInputStream(in)) {
            tag = NbtIo.read(input, NbtAccounter.unlimitedHeap());
        }
        int saved = NbtUtils.getDataVersion(tag, -1);
        if (saved < SharedConstants.getCurrentVersion().dataVersion().version()) {
            tag = DataFixTypes.CHUNK.updateToCurrentVersion(fixer, tag, saved);
        }
        SerializableChunkData chunk = SerializableChunkData.parse(height, containers, tag);
        if (chunk == null || chunk.chunkStatus() != ChunkStatus.FULL) {
            unfinished.incrementAndGet();
            return;
        }
        int sections = height.getSectionsCount();
        LodWorld.BlockSource[] blocks = new LodWorld.BlockSource[sections];
        LodWorld.BiomeSource[] biomes = new LodWorld.BiomeSource[sections];
        DataLayer[] blockLight = new DataLayer[sections];
        DataLayer[] skyLight = new DataLayer[sections + 1];
        for (SerializableChunkData.SectionData entry : chunk.sectionData()) {
            int slot = entry.y() - height.getMinSectionY();
            if (slot < 0 || slot > sections) {
                continue;
            }
            skyLight[slot] = entry.skyLight();
            LevelChunkSection section = entry.chunkSection();
            if (slot == sections || section == null) {
                continue;
            }
            blockLight[slot] = entry.blockLight();
            if (!section.hasOnlyAir()) {
                blocks[slot] = section.getStates()::get;
            }
            biomes[slot] = section.getBiomes()::get;
        }
        LightSource light = chunk.lightCorrect() ? new ChunkLight(height.getMinY(), blockLight, skyLight) : LightSource.DAYLIGHT;
        // The player may have come by in the meantime, and what the client received is newer.
        if (!world.hasRealChunk(chunkX, chunkZ)) {
            world.ingest(chunkX, chunkZ, height.getMinY(), blocks, biomes, light, false);
            taken.incrementAndGet();
        }
    }
}
