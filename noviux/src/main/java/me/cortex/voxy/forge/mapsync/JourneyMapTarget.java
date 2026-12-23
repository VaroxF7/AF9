package me.cortex.voxy.forge.mapsync;

import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * JourneyMap (5.10.x): the stand-in chunk is wrapped in JourneyMap's ChunkMD and drawn with its own ChunkRenderController into the day map of the
 * region image cache, the same calls its MapRegionTask makes for chunks it reads from the save. JourneyMap saves the images itself. Reflection only.
 */
final class JourneyMapTarget implements MapTarget {
    private final Class<?> clientClass, mapTypeClass, regionCoordClass, chunkMdClass, fileHandler, keyClass, handlerClass, cacheClass;
    private final Method jmInstance, getController, isMapping, jmWorldDir, mapTypeDay, fromChunkPos, getRegionData, handlerInstance, renderChunk, updateTextures, flush;
    private final Constructor<?> chunkMdCtor, keyCtor;
    private final Object cache;
    private volatile int sinceFlush;

    private JourneyMapTarget() throws Exception {
        String c = "journeymap.client.";
        clientClass = Class.forName(c + "JourneymapClient");
        mapTypeClass = Class.forName(c + "model.MapType");
        regionCoordClass = Class.forName(c + "model.RegionCoord");
        chunkMdClass = Class.forName(c + "model.ChunkMD");
        fileHandler = Class.forName(c + "io.FileHandler");
        keyClass = Class.forName("journeymap.common.nbt.RegionDataStorageHandler$Key");
        handlerClass = Class.forName("journeymap.common.nbt.RegionDataStorageHandler");
        cacheClass = Class.forName(c + "model.RegionImageCache");
        Class<?> controller = Class.forName(c + "cartography.ChunkRenderController");
        Class<?> regionData = Class.forName("journeymap.common.nbt.RegionData");
        jmInstance = clientClass.getMethod("getInstance");
        getController = clientClass.getMethod("getChunkRenderController");
        isMapping = clientClass.getMethod("isMapping");
        jmWorldDir = fileHandler.getMethod("getJMWorldDir", Minecraft.class);
        mapTypeDay = mapTypeClass.getMethod("day", net.minecraft.resources.ResourceKey.class);
        fromChunkPos = regionCoordClass.getMethod("fromChunkPos", File.class, mapTypeClass, int.class, int.class);
        chunkMdCtor = chunkMdClass.getConstructor(LevelChunk.class);
        keyCtor = keyClass.getConstructor(regionCoordClass, mapTypeClass);
        handlerInstance = handlerClass.getMethod("getInstance");
        getRegionData = handlerClass.getMethod("getRegionData", keyClass);
        renderChunk = controller.getMethod("renderChunk", regionCoordClass, mapTypeClass, chunkMdClass, regionData);
        cache = cacheClass.getField("INSTANCE").get(null);
        updateTextures = cacheClass.getMethod("updateTextures", boolean.class, boolean.class);
        flush = cacheClass.getMethod("flushToDiskAsync", boolean.class);
    }

    static MapTarget tryCreate() {
        try {
            Class.forName("journeymap.client.JourneymapClient");
        } catch (ClassNotFoundException e) {
            return null;
        }
        try {
            return new JourneyMapTarget();
        } catch (Throwable t) {
            Logger.error("noviux mapsync: JourneyMap is installed but its map classes look different, not feeding it", t);
            return null;
        }
    }

    @Override public String id() { return "journeymap"; }
    @Override public boolean clientThread() { return false; }

    @Override
    public boolean ready(ClientLevel level) {
        try {
            Object jm = jmInstance.invoke(null);
            return jm != null && Boolean.TRUE.equals(isMapping.invoke(jm));
        } catch (Throwable t) {
            return false;
        }
    }

    /** JourneyMap draws chunks of the world around the player itself, so those are never replaced */
    @Override
    public boolean hasRealData(ClientLevel level, int cx, int cz) {
        return level.getChunkSource().hasChunk(cx, cz);
    }

    @Override
    public boolean submit(ClientLevel level, LevelChunk chunk) {
        try {
            Minecraft mc = Minecraft.getInstance();
            File dir = (File) jmWorldDir.invoke(null, mc);
            Object type = mapTypeDay.invoke(null, level.dimension());
            int cx = chunk.getPos().x, cz = chunk.getPos().z;
            Object rc = fromChunkPos.invoke(null, dir, type, cx, cz);
            Object md = chunkMdCtor.newInstance(chunk);
            Object key = keyCtor.newInstance(rc, type);
            Object data = getRegionData.invoke(handlerInstance.invoke(null), key);
            Object ctl = getController.invoke(jmInstance.invoke(null));
            renderChunk.invoke(ctl, rc, type, md, data);
            if (++sinceFlush >= 256) {
                sinceFlush = 0;
                updateTextures.invoke(cache, true, false);
                flush.invoke(cache, false);
            }
            return true;
        } catch (Throwable t) {
            Logger.error("noviux mapsync: JourneyMap refused a chunk", t);
            return false;
        }
    }

    @Override
    public int backlog() {
        return 0;
    }
}
