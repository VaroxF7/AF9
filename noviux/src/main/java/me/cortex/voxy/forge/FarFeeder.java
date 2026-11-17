package me.cortex.voxy.forge;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.service.VoxelIngestService;
import me.cortex.voxy.commonImpl.VoxyCommon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local Forge port helper: on the integrated server, loads chunks beyond the view distance (from disk, or generating
 * them) in a spiral around the player and feeds them to Voxy, so far LODs exist before the player walks there.
 */
public final class FarFeeder {
    private FarFeeder() {}

    private static final LongOpenHashSet DONE = new LongOpenHashSet();
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
    private static int ringRadius = 0;
    private static int ringIndex = 0;
    private static long centreKey = Long.MIN_VALUE;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> feedDimension;
    private static long fed;
    private static long failed;
    private static long retried;
    private static long lastLog;
    private static long tickStartNs;
    /** smoothed duration of a server tick in ms, the feeder stands down when the server is slow */
    private static double tickMsEma = 0;
    private static long pauseUntilGameTime = -1;
    private static long skippedSlow;
    /** pregenerator state: the radius (chunks) the current pass covers, and whether every chunk of it has been requested and completed */
    private static volatile int passRadius = 0;
    private static volatile boolean passComplete = false;
    private static volatile long passTotal = 0;

    /** status for the options page / log: null when the pregenerator is off */
    public static String status() {
        if (!VoxyConfig.CONFIG.farGeneration) return null;
        if (passComplete && IN_FLIGHT.get() == 0) return "complete, all LODs inside " + passRadius + " chunks exist";
        long done = DONE.size();
        return "generating: " + done + " / " + passTotal + " chunks (radius " + passRadius + ")";
    }

    private record Pending(LevelChunk chunk, int tries) {}
    private static final java.util.ArrayDeque<Pending> SERVER_PENDING = new java.util.ArrayDeque<>();

    /** Chunky-style integration: any chunk the server loads or generates (Chunky pregen, other mods, the feeder) is ingested too. */
    @SubscribeEvent
    public static void onServerChunkLoad(ChunkEvent.Load event) {
        if (!VoxyConfig.CONFIG.farGeneration) return;
        if (event.getLevel().isClientSide() || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (!VoxyConfig.CONFIG.ingestEnabled || VoxyCommon.getInstance() == null) return;
        //chunks the feeder requested are ingested by the feeder itself when they complete, ingesting them twice only forces a second remesh of the same LOD sections
        if (DONE.contains(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z))) return;
        synchronized (SERVER_PENDING) {
            if (SERVER_PENDING.size() < 20000) SERVER_PENDING.add(new Pending(chunk, 0));
        }
    }

    private static void drainServerPending() {
        long budgetNs = Math.max(1, VoxyConfig.CONFIG.farGenerationBudgetMs) * 1_000_000L;
        long start = System.nanoTime();
        int size;
        synchronized (SERVER_PENDING) { size = SERVER_PENDING.size(); }
        for (int i = 0; i < size; i++) {
            Pending p;
            synchronized (SERVER_PENDING) { p = SERVER_PENDING.poll(); }
            if (p == null) break;
            boolean ok;
            try {
                ok = VoxelIngestService.tryAutoIngestChunk(p.chunk());
            } catch (Throwable t) {
                Logger.error("Server chunk ingest failed", t);
                ok = true;
            }
            if (ok) fed++;
            else if (p.tries() < 40) synchronized (SERVER_PENDING) { SERVER_PENDING.add(new Pending(p.chunk(), p.tries() + 1)); }
            if (System.nanoTime() - start > budgetNs) break;//out of budget, the rest waits for the next tick
        }
    }

    /** players breaking or placing blocks must never wait for world generation bookkeeping: stand down for two seconds */
    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof net.minecraft.world.level.Level l && !l.isClientSide()) pauseUntilGameTime = l.getGameTime() + 40;
    }

    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof net.minecraft.world.level.Level l && !l.isClientSide()) pauseUntilGameTime = l.getGameTime() + 40;
    }

    public static void reset() {
        DONE.clear();
        ringRadius = 0;
        ringIndex = 0;
        centreKey = Long.MIN_VALUE;
        feedDimension = null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!VoxyConfig.CONFIG.farGeneration) {
            tickStartNs = 0;
            return;
        }
        if (event.phase == TickEvent.Phase.START) {
            tickStartNs = System.nanoTime();
            return;
        }
        if (event.phase != TickEvent.Phase.END) return;
        if (tickStartNs != 0) {
            double ms = (System.nanoTime() - tickStartNs) / 1_000_000.0;
            tickMsEma = tickMsEma == 0 ? ms : tickMsEma * 0.9 + ms * 0.1;
            //a long tick means the server is behind ("Can't keep up"): back off hard for ten seconds, the world generation must never delay gameplay
            if (ms > 100.0) {
                var srv = event.getServer();
                if (srv != null && srv.overworld() != null) pauseUntilGameTime = Math.max(pauseUntilGameTime, srv.overworld().getGameTime() + 200);
            }
        }
        if (!VoxyConfig.CONFIG.isRenderingEnabled() || !VoxyConfig.CONFIG.ingestEnabled) return;
        if (!VoxyConfig.CONFIG.farGeneration) return;//pregenerator off: this class does nothing at all
        if (VoxyCommon.getInstance() == null) return;
        drainServerPending();
        var server = event.getServer();
        if (server == null) return;
        var players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        ServerPlayer player = players.get(0);
        ServerLevel level = player.serverLevel();
        //the player changed dimension (Nether, End, planets...): the chunks marked done belong to the other dimension, scan the new one from scratch
        if (feedDimension != level.dimension()) {
            reset();
            feedDimension = level.dimension();
            passComplete = false;
        }
        //stand down while the server is slow or the player is acting; ingest of what is already loaded still continues within its budget
        if (tickMsEma > 35.0 || level.getGameTime() < pauseUntilGameTime) {
            skippedSlow++;
            return;
        }

        int px = player.chunkPosition().x, pz = player.chunkPosition().z;
        long key = ChunkPos.asLong(px >> 3, pz >> 3);
        if (key != centreKey) {//player moved far enough, restart the spiral (already done chunks are skipped via DONE)
            centreKey = key;
            ringRadius = 0;
            ringIndex = 0;
            passComplete = false;
        }
        //pregenerator: covers exactly the LOD render distance around the player (the same value as the LOD render distance slider, in chunks)
        int maxRadius = Math.max(2, Math.round(VoxyConfig.CONFIG.sectionRenderDistance * 32f));
        if (maxRadius != passRadius) {//the LOD distance changed: scan again out to the new radius (finished chunks are skipped via DONE)
            passRadius = maxRadius;
            passTotal = Math.round(Math.PI * (double) maxRadius * maxRadius);
            passComplete = false;
            ringRadius = Math.min(ringRadius, maxRadius);
        }

        int started = 0;
        //request rate follows the spare tick time: nothing above 30 ms, one chunk above 20 ms, the configured rate below
        int allowedStarts = tickMsEma > 30.0 ? 0 : (tickMsEma > 20.0 ? 1 : Math.max(1, VoxyConfig.CONFIG.farGenerationPerTick));
        while (IN_FLIGHT.get() < 4 && started < allowedStarts && ringRadius <= maxRadius) {
            int r = ringRadius;
            int cx, cz;
            if (r == 0) {
                cx = px; cz = pz;
                ringRadius++; ringIndex = 0;
            } else {
                int side = 8 * r;
                int i = ringIndex++;
                if (i >= side) { ringRadius++; ringIndex = 0; continue; }
                //walk the square ring of radius r
                int s = 2 * r;
                int seg = i / s, off = i % s;
                switch (seg) {
                    case 0 -> { cx = px - r + off; cz = pz - r; }
                    case 1 -> { cx = px + r; cz = pz - r + off; }
                    case 2 -> { cx = px + r - off; cz = pz + r; }
                    default -> { cx = px - r; cz = pz + r - off; }
                }
            }
            //feed the whole circle from the server side (exact lighting), including the vanilla range: one consistent data source, no seam at the vanilla edge
            long ck = ChunkPos.asLong(cx, cz);
            //round LOD area (the LOD distance is a circle), nothing is generated in the square's corners
            long ddx = cx - px, ddz = cz - pz;
            if (ddx * ddx + ddz * ddz > (long) maxRadius * maxRadius) continue;
            if (!DONE.add(ck)) continue;
            started++;
            IN_FLIGHT.incrementAndGet();
            try {
                final long fck = ck;
                level.getChunkSource().getChunkFuture(cx, cz, ChunkStatus.FULL, true).whenCompleteAsync((res, err) -> {
                    try {
                        LevelChunk lc = (err == null && res != null) ? res.left().filter(c -> c instanceof LevelChunk).map(c -> (LevelChunk) c).orElse(null) : null;
                        if (lc == null) {
                            failed++;
                            DONE.remove(fck);//retry on the next spiral pass
                        } else {
                            //never voxelise inside the completion callback (it runs on the server thread): queue it, the budgeted drain handles it
                            synchronized (SERVER_PENDING) { if (SERVER_PENDING.size() < 6000) SERVER_PENDING.add(new Pending(lc, 0)); }
                        }
                    } catch (Throwable t) {
                        Logger.error("Far feeder ingest failed", t);
                    } finally {
                        IN_FLIGHT.decrementAndGet();
                    }
                }, server);
            } catch (Throwable t) {
                IN_FLIGHT.decrementAndGet();
                Logger.error("Far feeder request failed", t);
            }
        }
        if (ringRadius > maxRadius && !passComplete) {
            passComplete = true;
            Logger.info("pregenerator: pass over radius " + maxRadius + " chunks requested, waiting for the last chunks");
        }
        long now = System.currentTimeMillis();
        if (now - lastLog > 10000 && !(passComplete && IN_FLIGHT.get() == 0 && now - lastLog < 60000)) {
            lastLog = now;
            Logger.info("far feeder: ring=" + ringRadius + "/" + maxRadius + " requested=" + DONE.size() + " fed=" + fed + " failed=" + failed + " retried=" + retried + " queued=" + SERVER_PENDING.size() + " inFlight=" + IN_FLIGHT.get() + " tickMs=" + String.format("%.1f", tickMsEma) + " skipped=" + skippedSlow);
        }
    }
}
