package me.cortex.voxy.forge;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Noviux beacon beams: remembers which beacons are lit, so {@link NoviuxBeaconRender} can draw their beams out to the LOD distance.
 *
 * Nothing is scanned. Each ticking beacon reports itself once a second ({@code MixinBeaconBlockEntity}): in singleplayer / when hosting that is the
 * internal server's beacon, so a beacon is known about a second after it lights up and forgotten when it goes dark; on a remote server the client's own
 * copy reports. A broken beacon is forgotten when its chunk is loaded and the block is gone. The list is stored per world and dimension next to the
 * LOD store, so the beams are there right after joining. The LOD voxel data is not touched. Cosmetic: only the beacon itself is read, nothing in the
 * world is changed, and a dedicated server runs none of this.
 */
public final class NoviuxBeacons {
    private NoviuxBeacons() {}

    /** a beacon: position and beam sections (height, rgb) from the bottom up; no sections = reported dark */
    record Beacon(long pos, int[] heights, float[][] colors) {}

    /** reports waiting for the client thread (they come from the server thread in singleplayer), newest per beacon */
    private static final Map<ResourceKey<Level>, Map<Long, Beacon>> PENDING = new ConcurrentHashMap<>();
    /** lit beacons of the current client level (client thread only) */
    private static final Map<Long, Beacon> BEACONS = new HashMap<>();
    private static ClientLevel level;
    private static Path file;
    private static boolean dirty;
    private static int ticks;
    private static volatile boolean loggedFirst, failedOnce;

    static void init() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(NoviuxBeacons.class);
    }

    static Collection<Beacon> beacons(ClientLevel cl) {
        return cl == level ? BEACONS.values() : List.of();
    }

    /**
     * Called by a ticking beacon (server thread or client thread).
     *
     * @param settled the beacon has ticked long enough that an empty beam means it is off
     */
    public static void observe(Level lvl, BeaconBlockEntity be, boolean settled) {
        try {
            var mc = Minecraft.getInstance();
            if (lvl instanceof ServerLevel sl) {
                //only the game's own internal server, and only its real levels (not another mod's stand-in level)
                var server = mc.getSingleplayerServer();
                if (server == null || sl.getServer() != server || server.getLevel(sl.dimension()) != sl) return;
            } else {
                //with an internal server its report is the true one; the client copy only counts on a remote server
                if (mc.hasSingleplayerServer() || lvl != mc.level) return;
            }
            var sections = be.getBeamSections();
            if (sections.isEmpty() && !settled) return;
            int n = sections.size();
            int[] h = new int[n];
            float[][] c = new float[n][];
            for (int i = 0; i < n; i++) {
                h[i] = sections.get(i).getHeight();
                c[i] = sections.get(i).getColor().clone();
            }
            long pos = be.getBlockPos().asLong();
            PENDING.computeIfAbsent(lvl.dimension(), k -> new ConcurrentHashMap<>()).put(pos, new Beacon(pos, h, c));
            if (n > 0 && !loggedFirst) {
                loggedFirst = true;
                Logger.info("noviux beacons: first lit beacon reported by the " + (lvl.isClientSide ? "client" : "internal server") + " at " + be.getBlockPos().toShortString());
            }
        } catch (Throwable t) {
            if (!failedOnce) {
                failedOnce = true;
                Logger.error("noviux beacon report failed", t);
            }
        }
    }

    // ---- client thread ----

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var cl = Minecraft.getInstance().level;
        if (cl == null) return;
        if (cl != level) {
            save();
            level = cl;
            BEACONS.clear();
            file = null;
            dirty = false;
        }
        var instance = VoxyCommon.getInstance();
        if (file == null && instance != null) open(cl, instance);
        //with a store, apply reports only once it is read, so a saved entry never overrides a newer report
        if (file != null || instance == null) drain(cl);
        ticks++;
        if (ticks % 40 == 0) forgetBroken(cl);
        if (ticks % 200 == 0) save();
    }

    private static void drain(ClientLevel cl) {
        var reports = PENDING.get(cl.dimension());
        if (reports == null) return;
        for (var key : reports.keySet()) {
            var b = reports.remove(key);
            if (b == null) continue;
            if (b.heights.length == 0) {
                if (BEACONS.remove(key) != null) dirty = true;
                continue;
            }
            var old = BEACONS.put(key, b);
            if (old == null || !Arrays.equals(old.heights, b.heights) || !Arrays.deepEquals(old.colors, b.colors)) dirty = true;
        }
    }

    private static void forgetBroken(ClientLevel cl) {
        var it = BEACONS.values().iterator();
        while (it.hasNext()) {
            var pos = BlockPos.of(it.next().pos);
            //ClientLevel.hasChunk always answers true, so ask the chunk source whether the chunk is really there
            var chunk = cl.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
            if (chunk != null && !chunk.getBlockState(pos).is(Blocks.BEACON)) {
                it.remove();
                dirty = true;
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        if (level != null) drain(level);
        save();
        level = null;
        BEACONS.clear();
        PENDING.clear();
        file = null;
        dirty = false;
    }

    /** a new internal server: drop whatever the previous world's server still reported while closing */
    @SubscribeEvent
    public static void onServerStart(ServerAboutToStartEvent e) {
        PENDING.clear();
    }

    // ---- per world storage ----

    private static void open(ClientLevel cl, Object instance) {
        try {
            var wi = WorldIdentifier.of(cl);
            if (!(instance instanceof me.cortex.voxy.client.VoxyClientInstance ci) || wi == null) return;
            file = ci.getStorageBasePath().resolve(wi.getWorldId()).resolve("noviux-beacons.bin");
            load();
        } catch (Throwable t) {
            Logger.error("noviux beacon store open failed", t);
        }
    }

    private static void load() {
        if (!Files.exists(file)) return;
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != 1) return;
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                long pos = in.readLong();
                int n = in.readInt();
                if (n < 1 || n > 4096) return;
                int[] h = new int[n];
                float[][] c = new float[n][3];
                for (int s = 0; s < n; s++) {
                    h[s] = in.readInt();
                    c[s][0] = in.readFloat(); c[s][1] = in.readFloat(); c[s][2] = in.readFloat();
                }
                BEACONS.putIfAbsent(pos, new Beacon(pos, h, c));
            }
        } catch (Throwable t) {
            Logger.error("noviux beacon store read failed", t);
        }
    }

    private static void save() {
        if (!dirty || file == null) return;
        dirty = false;
        List<Beacon> snap = new ArrayList<>(BEACONS.values());
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(1);
                out.writeInt(snap.size());
                for (var b : snap) {
                    out.writeLong(b.pos);
                    out.writeInt(b.heights.length);
                    for (int s = 0; s < b.heights.length; s++) {
                        out.writeInt(b.heights[s]);
                        out.writeFloat(b.colors[s][0]); out.writeFloat(b.colors[s][1]); out.writeFloat(b.colors[s][2]);
                    }
                }
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable t) {
            Logger.error("noviux beacon store write failed", t);
        }
    }
}
