package me.cortex.voxy.common.world.service;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.thread.Service;
import me.cortex.voxy.common.thread.ServiceManager;
import me.cortex.voxy.common.voxelization.ILightingSupplier;
import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldConversionFactory;
import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.IntPredicate;

public class VoxelIngestService {
    private static final ThreadLocal<VoxelizedSection> SECTION_CACHE = ThreadLocal.withInitial(VoxelizedSection::createEmpty);
    private final Service service;

    private record IngestSection(
            int cx,
            int cy,
            int cz,
            WorldEngine world,
            @Nullable PalettedContainerRO<BlockState> blockStates,
            @Nullable PalettedContainerRO<Holder<Biome>> biomes,
            @Nullable DataLayer blockLight,
            @Nullable DataLayer skyLight
    ) {}

    private final ConcurrentLinkedDeque<IngestSection> ingestQueue = new ConcurrentLinkedDeque<>();
    private final Object lifecycleLock = new Object();
    private volatile boolean isShutdown = false;

    public VoxelIngestService(ServiceManager pool) {
        this.service = pool.createServiceNoCleanup(() -> this::processJob, 5000, "Ingest service");
    }

    private void processJob() {
        var task = this.ingestQueue.poll();
        if (task == null) {
            return;
        }
        try {
            if (!task.world.isLive()) {
                return;
            }
            var vs = SECTION_CACHE.get().setPosition(task.cx, task.cy, task.cz);
            boolean hasLight = isNonEmptyLight(task.blockLight) || isNonEmptyLight(task.skyLight);

            if (task.blockStates == null && !hasLight) {
                WorldUpdater.insertUpdate(task.world, vs.zero());
            } else if (task.blockStates == null) {
                VoxelizedSection csec = WorldConversionFactory.convertAir(vs, getLightingSupplier(task));
                WorldVoxilizedSectionMipper.mipSection(csec, task.world.getMapper());
                WorldUpdater.insertUpdate(task.world, csec);
            } else {
                VoxelizedSection csec = WorldConversionFactory.convert(
                        vs,
                        task.world.getMapper(),
                        task.blockStates,
                        task.biomes,
                        getLightingSupplier(task)
                );
                WorldVoxilizedSectionMipper.mipSection(csec, task.world.getMapper());
                WorldUpdater.insertUpdate(task.world, csec);
            }
        } finally {
            // Release the ref we had acquired for the world
            task.world.releaseRef();
        }
    }

    private static boolean isNonEmptyLight(@Nullable DataLayer layer) {
        return layer != null && !layer.isEmpty();
    }

    @Nullable
    private static DataLayer copyLightIfUseful(@Nullable DataLayer layer) {
        if (layer == null || layer.isEmpty()) {
            return null;
        }
        return layer.copy();
    }

    @Nullable
    private static PalettedContainerRO<BlockState> snapshotBlockStates(@Nullable LevelChunkSection section) {
        if (section == null || section.hasOnlyAir()) {
            return null;
        }
        return section.getStates().copy();
    }

    @Nullable
    private static PalettedContainerRO<Holder<Biome>> snapshotBiomes(@Nullable PalettedContainerRO<Holder<Biome>> biomes) {
        if (biomes == null) {
            return null;
        }
        if (biomes instanceof PalettedContainer<Holder<Biome>> pc) {
            return pc.copy();
        }
        return biomes.recreate();
    }

    @NotNull
    private static ILightingSupplier getLightingSupplier(IngestSection task) {
        ILightingSupplier supplier = (x, y, z) -> (byte) 0;
        var sla = task.skyLight;
        var bla = task.blockLight;
        boolean sl = sla != null && !sla.isEmpty();
        boolean bl = bla != null && !bla.isEmpty();
        if (sl || bl) {
            if (sl && bl) {
                supplier = (x, y, z) -> {
                    int block = Math.min(15, bla.get(x, y, z));
                    int sky = Math.min(15, sla.get(x, y, z));
                    return (byte) (sky | (block << 4));
                };
            } else if (bl) {
                supplier = (x, y, z) -> {
                    int block = Math.min(15, bla.get(x, y, z));
                    return (byte) (block << 4);
                };
            } else {
                supplier = (x, y, z) -> {
                    int sky = Math.min(15, sla.get(x, y, z));
                    return (byte) sky;
                };
            }
        }
        return supplier;
    }

    private static boolean shouldIngestSection(LevelChunkSection section, int cx, int cy, int cz) {
        return true;
    }

    private boolean enqueueTask(IngestSection entry) {
        synchronized (this.lifecycleLock) {
            if (this.isShutdown || !this.service.isLive() || !entry.world.isLive()) {
                return false;
            }
            entry.world.acquireRef();
            this.ingestQueue.add(entry);
            try {
                this.service.execute();
                return true;
            } catch (Exception e) {
                Logger.error("Executing had an error: assume shutting down, aborting", e);
                if (this.ingestQueue.removeLastOccurrence(entry)) {
                    entry.world.releaseRef();
                }
                return false;
            }
        }
    }

    public boolean enqueueIngest(WorldEngine engine, LevelChunk chunk) {
        return this.enqueueIngest(engine, chunk, null, false);
    }

    public boolean enqueueIngest(WorldEngine engine, LevelChunk chunk, @Nullable IntPredicate sectionYFilter, boolean forceUnlitEmpty) {
        if (this.isShutdown || !this.service.isLive()) {
            return false;
        }
        if (!engine.isLive()) {
            return false;
        }

        engine.markActive();

        var lightingProvider = chunk.getLevel().getLightEngine();
        boolean gotLighting = false;

        int i = chunk.getMinSection() - 1;
        boolean allEmpty = true;
        for (var section : chunk.getSections()) {
            i++;
            if (section == null || !shouldIngestSection(section, chunk.getPos().x, i, chunk.getPos().z)) continue;
            allEmpty &= section.hasOnlyAir();
            var pos = SectionPos.of(chunk.getPos(), i);
            if (lightingProvider.getDebugSectionType(LightLayer.SKY, pos) != LayerLightSectionStorage.SectionType.LIGHT_AND_DATA
                    && lightingProvider.getDebugSectionType(LightLayer.BLOCK, pos) != LayerLightSectionStorage.SectionType.LIGHT_AND_DATA) {
                continue;
            }
            gotLighting = true;
        }

        if (!gotLighting) {
            if (allEmpty && forceUnlitEmpty) {
                i = chunk.getMinSection() - 1;
                for (var section : chunk.getSections()) {
                    i++;
                    if (section == null || !shouldIngestSection(section, chunk.getPos().x, i, chunk.getPos().z)) continue;
                    if (sectionYFilter != null && !sectionYFilter.test(i)) continue;
                    if (!this.enqueueTask(new IngestSection(chunk.getPos().x, i, chunk.getPos().z, engine, null, null, null, null))) {
                        break;
                    }
                }
            }
            return false;
        }

        var blp = lightingProvider.getLayerListener(LightLayer.BLOCK);
        var slp = lightingProvider.getLayerListener(LightLayer.SKY);

        i = chunk.getMinSection() - 1;
        for (var section : chunk.getSections()) {
            i++;
            if (section == null || !shouldIngestSection(section, chunk.getPos().x, i, chunk.getPos().z)) continue;
            if (sectionYFilter != null && !sectionYFilter.test(i)) continue;

            var pos = SectionPos.of(chunk.getPos(), i);
            var bl = copyLightIfUseful(blp.getDataLayerData(pos));
            var sl = copyLightIfUseful(slp.getDataLayerData(pos));

            // Snapshot immutable containers on the chunk-owner thread to prevent concurrent modification races
            PalettedContainerRO<BlockState> blockSnap = snapshotBlockStates(section);
            PalettedContainerRO<Holder<Biome>> biomeSnap = blockSnap != null ? snapshotBiomes(section.getBiomes()) : null;

            if (!this.enqueueTask(new IngestSection(chunk.getPos().x, i, chunk.getPos().z, engine, blockSnap, biomeSnap, bl, sl))) {
                break;
            }
        }
        return true;
    }

    /**
     * Enqueues pre-cloned section containers (for example from Embeddium's {@code ClonedChunkSection}).
     * Light layers are copied so subsequent main-thread light edits cannot race with background voxelization.
     */
    public boolean enqueueClonedSection(
            WorldEngine engine,
            int x,
            int y,
            int z,
            @Nullable PalettedContainerRO<BlockState> blockData,
            @Nullable PalettedContainerRO<Holder<Biome>> biomeData,
            @Nullable DataLayer blockLight,
            @Nullable DataLayer skyLight
    ) {
        if (this.isShutdown || !this.service.isLive() || !engine.isLive()) {
            return false;
        }
        engine.markActive();
        DataLayer bl = copyLightIfUseful(blockLight);
        DataLayer sl = copyLightIfUseful(skyLight);
        return this.enqueueTask(new IngestSection(x, y, z, engine, blockData, biomeData, bl, sl));
    }

    public int getTaskCount() {
        return this.service.numJobs();
    }

    public void shutdown() {
        synchronized (this.lifecycleLock) {
            this.isShutdown = true;
        }
        this.service.shutdown();
        synchronized (this.lifecycleLock) {
            while (!this.ingestQueue.isEmpty()) {
                // Manually release all remaining world refs
                this.ingestQueue.pop().world.releaseRef();
            }
        }
    }

    // Utility method to ingest a chunk into the given WorldIdentifier or world
    public static boolean tryIngestChunk(WorldIdentifier worldId, LevelChunk chunk) {
        return tryIngestChunk(worldId, chunk, null, false);
    }

    public static boolean tryIngestChunk(WorldIdentifier worldId, LevelChunk chunk, @Nullable IntPredicate sectionYFilter, boolean forceUnlitEmpty) {
        if (worldId == null) return false;
        var instance = VoxyCommon.getInstance();
        if (instance == null || !instance.isRunning()) return false;
        if (!instance.isIngestEnabled(worldId)) return false;
        var engine = instance.getOrCreate(worldId);
        if (engine == null || !engine.isLive()) return false;
        return instance.getIngestService().enqueueIngest(engine, chunk, sectionYFilter, forceUnlitEmpty);
    }

    // Try to automatically ingest the chunk into the correct world
    public static boolean tryAutoIngestChunk(LevelChunk chunk) {
        return tryIngestChunk(WorldIdentifier.of(chunk.getLevel()), chunk);
    }

    public static boolean tryIngestClonedSection(
            WorldIdentifier worldId,
            int x,
            int y,
            int z,
            @Nullable PalettedContainerRO<BlockState> blockData,
            @Nullable PalettedContainerRO<Holder<Biome>> biomeData,
            @Nullable DataLayer blockLight,
            @Nullable DataLayer skyLight
    ) {
        if (worldId == null) return false;
        var instance = VoxyCommon.getInstance();
        if (instance == null || !instance.isRunning()) return false;
        if (!instance.isIngestEnabled(worldId)) return false;
        var engine = instance.getOrCreate(worldId);
        if (engine == null || !engine.isLive()) return false;
        return instance.getIngestService().enqueueClonedSection(engine, x, y, z, blockData, biomeData, blockLight, skyLight);
    }

    private boolean rawIngest0(WorldEngine engine, @Nullable LevelChunkSection section, int x, int y, int z, @Nullable DataLayer bl, @Nullable DataLayer sl) {
        if (this.isShutdown || !this.service.isLive() || !engine.isLive()) {
            return false;
        }
        engine.markActive();
        PalettedContainerRO<BlockState> blockSnap = snapshotBlockStates(section);
        PalettedContainerRO<Holder<Biome>> biomeSnap = (blockSnap != null && section != null) ? snapshotBiomes(section.getBiomes()) : null;
        return this.enqueueTask(new IngestSection(x, y, z, engine, blockSnap, biomeSnap, copyLightIfUseful(bl), copyLightIfUseful(sl)));
    }

    public static boolean rawIngest(WorldIdentifier id, @Nullable LevelChunkSection section, int x, int y, int z, @Nullable DataLayer bl, @Nullable DataLayer sl) {
        if (id == null) return false;
        var instance = VoxyCommon.getInstance();
        if (instance == null || !instance.isRunning()) return false;
        if (!instance.isIngestEnabled(id)) return false;
        var engine = id.getOrCreateEngine();
        if (engine == null || !engine.isLive()) return false;
        return rawIngest(engine, section, x, y, z, bl, sl);
    }

    public static boolean rawIngest(WorldEngine engine, @Nullable LevelChunkSection section, int x, int y, int z, @Nullable DataLayer bl, @Nullable DataLayer sl) {
        if (section != null && !shouldIngestSection(section, x, y, z)) return false;
        if (engine.instanceIn == null || !engine.isLive()) return false;
        if (!engine.instanceIn.isIngestEnabled(null)) return false;
        return engine.instanceIn.getIngestService().rawIngest0(engine, section, x, y, z, bl, sl);
    }
}
