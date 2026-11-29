package me.cortex.voxy.server;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.service.VoxelIngestService;
import me.cortex.voxy.commonImpl.VoxyCommon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The server's LOD store (dedicated server or the hosting player's game): every chunk the server has loaded, for whatever player, becomes LODs,
 * so they can be handed to players (LodSync). Nothing is generated for it: only chunks the game loads anyway are recorded (Janne 2026-11-14:
 * the server must not generate chunks). A dedicated server gets its own store in {@code <world>/voxy}; a hosted world shares the host's store,
 * which is the same folder.
 */
public final class LodServer {
    private LodServer() {}

    private static boolean factorySet;

    /** chunks waiting to be recorded (loaded, or saved after changes), newest state wins; recorded on the server thread within a budget */
    private static final Map<Long, Pending> PENDING = new LinkedHashMap<>();
    private static final int MAX_PENDING = 50_000;
    private static final int MAX_TRIES = 200; // about 10 s of ticks waiting for the chunk's light

    private record Pending(LevelChunk chunk, int tries) {}

    private static long recorded, dropped;
    private static boolean startReported;

    public static boolean dedicated() {
        return FMLEnvironment.dist.isDedicatedServer();
    }

    @SubscribeEvent
    public static void onServerStarting(ServerAboutToStartEvent event) {
        if (!dedicated() || !LodServerConfig.get().enabled) return;
        var worldRoot = event.getServer().getWorldPath(LevelResource.ROOT);
        try {
            if (!factorySet) {
                VoxyCommon.setInstanceFactory(() -> ServerVoxyInstance.create(worldRoot));
                factorySet = true;
            }
            VoxyCommon.createInstance();
            Logger.info("Noviux LOD server: storing LODs of loaded chunks in " + worldRoot.resolve("voxy"));
        } catch (Throwable t) {
            Logger.error("Noviux LOD server could not start its LOD store, multiplayer LODs are off", t);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        synchronized (PENDING) {
            PENDING.clear();
        }
        if (recorded + dropped > 0) Logger.info("Noviux LOD server: " + recorded + " chunk records written, " + dropped + " chunks given up (no light)");
        recorded = dropped = 0;
        startReported = false;
        if (dedicated()) VoxyCommon.shutdownInstance();
    }

    private static boolean serverChunk(ChunkEvent event) {
        return event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk && records(level);
    }

    /**
     * A dedicated server always records. A single player world does not: the player's own game records every chunk it receives already, so
     * this would do the same work twice; it starts once the world is opened to others (LAN, Essential) or someone else is online.
     */
    static boolean records(ServerLevel level) {
        if (dedicated()) return true;
        var server = level.getServer();
        return server.isPublished() || server.getPlayerCount() > 1;
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (serverChunk(event)) queue((LevelChunk) event.getChunk());
    }

    /** a loaded chunk that changed is saved every few minutes (and when it unloads): record its new state */
    @SubscribeEvent
    public static void onChunkSave(ChunkDataEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk && records(level)) queue(chunk);
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!serverChunk(event) || !LodServerConfig.get().enabled) return;
        LevelChunk chunk = (LevelChunk) event.getChunk();
        synchronized (PENDING) {
            PENDING.remove(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z) ^ dimensionSalt(chunk));
        }
        // the light data is still there now and gone after the unload, so this one is recorded right away
        try {
            VoxelIngestService.tryAutoIngestChunk(chunk);
        } catch (Throwable t) {
            Logger.error("Recording an unloading chunk failed", t);
        }
    }

    private static long dimensionSalt(LevelChunk chunk) {
        return ((long) chunk.getLevel().dimension().location().hashCode()) << 40;
    }

    private static void queue(LevelChunk chunk) {
        if (!LodServerConfig.get().enabled) return;
        long key = ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z) ^ dimensionSalt(chunk);
        synchronized (PENDING) {
            PENDING.remove(key);
            if (PENDING.size() < MAX_PENDING) PENDING.put(key, new Pending(chunk, 0));
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (VoxyCommon.getInstance() == null) return; // hosted world before the host's LOD store is up: keep the queue
        long budget = LodServerConfig.get().recordBudgetMsPerTick * 1_000_000L;
        long start = System.nanoTime();
        int n;
        synchronized (PENDING) {
            n = PENDING.size();
        }
        for (int i = 0; i < n && System.nanoTime() - start < budget; i++) {
            Map.Entry<Long, Pending> next;
            synchronized (PENDING) {
                Iterator<Map.Entry<Long, Pending>> it = PENDING.entrySet().iterator();
                if (!it.hasNext()) break;
                next = it.next();
                it.remove();
            }
            Pending p = next.getValue();
            boolean done;
            try {
                // false while the chunk has no light yet (freshly generated): it goes to the back of the queue and is tried again
                done = VoxelIngestService.tryAutoIngestChunk(p.chunk());
            } catch (Throwable t) {
                Logger.error("Recording a chunk failed", t);
                done = true;
            }
            if (done) {
                recorded++;
            } else if (p.tries() < MAX_TRIES) {
                synchronized (PENDING) {
                    PENDING.putIfAbsent(next.getKey(), new Pending(p.chunk(), p.tries() + 1));
                }
            } else if (dropped++ == 0) {
                Logger.warn("Noviux LOD server: a chunk got no light in time and has no LOD yet: " + p.chunk().getPos());
            }
        }
        if (!startReported && n > 0 && pending() == 0) {
            startReported = true;
            Logger.info("Noviux LOD server: the chunks loaded at server start are done, " + recorded + " recorded, " + dropped + " given up");
        }
    }

    public static int pending() {
        synchronized (PENDING) {
            return PENDING.size();
        }
    }
}
