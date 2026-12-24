package me.cortex.voxy.forge.mapsync;

import me.cortex.voxy.common.Logger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.resources.ResourceKey;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * FTB Chunks (2001.x): the stand-in chunk goes through FTB's own ChunkUpdateTask, so colours, tints, heights and the save format are exactly what FTB
 * writes for a chunk the player has walked through. Reflection only.
 */
final class FtbChunksTarget implements MapTarget {
    private final Method release;
    private final Method getInstance, getDimension, getRegion, getMapChunk, regionFromChunk, xzOf, getDataNoSync, queue, queueSize, getVersion;
    private final Constructor<?> updateCtor;
    private final Class<?> managerClass;

    private FtbChunksTarget(Class<?> manager, Class<?> dimension, Class<?> region, Class<?> chunk, Class<?> xz, Class<?> task, Class<?> queueClass, Class<?> mapTask) throws Exception {
        this.managerClass = manager;
        this.getInstance = manager.getMethod("getInstance");
        this.getDimension = manager.getMethod("getDimension", ResourceKey.class);
        this.getRegion = dimension.getMethod("getRegion", xz);
        this.getMapChunk = region.getMethod("getMapChunk", xz);
        this.getDataNoSync = region.getMethod("getDataBlockingNoSync");
        this.regionFromChunk = xz.getMethod("regionFromChunk", ChunkPos.class);
        this.xzOf = xz.getMethod("of", ChunkPos.class);
        this.getVersion = chunk.getMethod("getVersion");
        this.release = region.getMethod("release", boolean.class);
        this.updateCtor = task.getConstructor(manager, Level.class, net.minecraft.world.level.chunk.ChunkAccess.class, ChunkPos.class);
        this.queue = queueClass.getMethod("queue", mapTask);
        this.queueSize = queueClass.getMethod("queueSize");
    }

    static MapTarget tryCreate() {
        try {
            String p = "dev.ftb.mods.ftbchunks.client.";
            return new FtbChunksTarget(Class.forName(p + "map.MapManager"), Class.forName(p + "map.MapDimension"), Class.forName(p + "map.MapRegion"),
                    Class.forName(p + "map.MapChunk"), Class.forName("dev.ftb.mods.ftblibrary.math.XZ"), Class.forName(p + "map.ChunkUpdateTask"),
                    Class.forName(p + "ClientTaskQueue"), Class.forName(p + "map.MapTask"));
        } catch (ClassNotFoundException e) {
            return null;//not installed
        } catch (Throwable t) {
            Logger.error("noviux mapsync: FTB Chunks is installed but its map classes look different, not feeding it", t);
            return null;
        }
    }

    @Override public String id() { return "ftbchunks"; }
    @Override public boolean clientThread() { return true; }

    private Object manager() {
        try {
            Optional<?> o = (Optional<?>) getInstance.invoke(null);
            return o.orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean ready(ClientLevel level) {
        Object m = manager();
        try {
            return m != null && !(boolean) managerClass.getMethod("isInvalid").invoke(m);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean hasRealData(ClientLevel level, int cx, int cz) {
        try {
            Object m = manager();
            if (m == null) return true;
            Object dim = getDimension.invoke(m, level.dimension());
            ChunkPos cp = new ChunkPos(cx, cz);
            Object region = getRegion.invoke(dim, regionFromChunk.invoke(null, cp));
            if (region == null) return false;
            getDataNoSync.invoke(region);//makes sure the saved chunk list of the region is loaded
            Object mc = getMapChunk.invoke(region, xzOf.invoke(null, cp));
            return mc != null && (int) getVersion.invoke(mc) > 0;
        } catch (Throwable t) {
            return true;//when unsure never overwrite
        }
    }

    @Override
    public boolean submit(ClientLevel level, LevelChunk chunk) {
        try {
            Object m = manager();
            if (m == null) return false;
            Object task = updateCtor.newInstance(m, level, chunk, chunk.getPos());
            queue.invoke(null, task);
            return true;
        } catch (Throwable t) {
            Logger.error("noviux mapsync: FTB Chunks refused a chunk", t);
            return false;
        }
    }

    /** FTB keeps every region it touched in memory (about 5 MB each) until it is stale: write the finished region out and drop it now (never the one the player stands in) */
    @Override
    public void regionFinished(ClientLevel level, int rx, int rz) {
        try {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null && (player.getBlockX() >> 9) == rx && (player.getBlockZ() >> 9) == rz) return;
            Object m = manager();
            if (m == null) return;
            Object dim = getDimension.invoke(m, level.dimension());
            ChunkPos cp = new ChunkPos(rx << 5, rz << 5);
            Object region = getRegion.invoke(dim, regionFromChunk.invoke(null, cp));
            if (region != null) release.invoke(region, false);
        } catch (Throwable t) {
            //only an optimisation
        }
    }

    @Override
    public int backlog() {
        try {
            return (int) queueSize.invoke(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}
