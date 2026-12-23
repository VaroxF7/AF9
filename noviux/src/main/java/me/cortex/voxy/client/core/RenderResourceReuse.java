package me.cortex.voxy.client.core;

import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.client.core.model.ModelFactory;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.util.ThreadUtils;
import me.cortex.voxy.common.util.TrackedObject;

import java.util.ArrayList;

import static org.lwjgl.opengl.ARBSparseBuffer.GL_SPARSE_STORAGE_BIT_ARB;
import static org.lwjgl.opengl.GL11.GL_RGBA8;
import static org.lwjgl.opengl.GL11C.*;

//System to allow reuse/recycling of render buffer/texture allocations
// specfically the geometry buffer and texture atlas allocation
public class RenderResourceReuse {
    private static final ArrayList<GlTexture> MODEL_TEXTURE_CACHE = new ArrayList<>();
    private static final ArrayList<GlBuffer> GEOMETRY_BUFFER_CACHE = new ArrayList<>();

    //Clears and frees any cached resources (used when the entire instance is shutdown)
    public static void clearResources() {
        MODEL_TEXTURE_CACHE.forEach(TrackedObject::free);
        GEOMETRY_BUFFER_CACHE.forEach(TrackedObject::free);
        MODEL_TEXTURE_CACHE.clear();
        GEOMETRY_BUFFER_CACHE.clear();
    }


    /** height of one row of models in the atlas: 3x2 faces per model */
    public static final int ATLAS_ROW_HEIGHT = ModelFactory.MODEL_TEXTURE_SIZE*2;

    /** a cached atlas keeps the size it had grown to */
    public static GlTexture getOrCreateModelStoreTextureAtlas() {
        if (!MODEL_TEXTURE_CACHE.isEmpty()) {
            return MODEL_TEXTURE_CACHE.remove(0).zero();
        }
        return createModelStoreTextureAtlas(ModelStore.INITIAL_ATLAS_ROWS);
    }

    public static GlTexture createModelStoreTextureAtlas(int rows) {
        return new GlTexture().store(GL_RGBA8,
                    Integer.numberOfTrailingZeros(ModelFactory.MODEL_TEXTURE_SIZE),
                    ModelFactory.MODEL_TEXTURE_SIZE*3*ModelStore.ATLAS_COLUMNS,
                    ATLAS_ROW_HEIGHT*rows)
                .name("ModelTextures");
    }
    public static void giveBackModelStoreTextureAtlas(GlTexture texture) {
        MODEL_TEXTURE_CACHE.add(texture);
    }

    /** debug/test only: -Dnoviux.forceSparseGeometry=true takes the NVIDIA (Windows) sparse geometry buffer path on any GPU with GL_ARB_sparse_buffer, so it can be tested on AMD */
    public static final boolean FORCE_SPARSE_GEOMETRY = Boolean.getBoolean("noviux.forceSparseGeometry");

    /** NVIDIA on Windows allocates the geometry buffer as a sparse buffer (upstream Voxy workaround), every other GPU as a plain buffer */
    public static boolean useSparseGeometry() {
        return Capabilities.INSTANCE.sparseBuffer && ((Capabilities.INSTANCE.isNvidia && ThreadUtils.isWindows) || FORCE_SPARSE_GEOMETRY);
    }

    static GlBuffer getOrCreateGeometryBuffer() {
        GlBuffer buffer = null;
        //Noviux: a cached buffer is only reused when it still has the size the VRAM settings ask for (they can change between renderer rebuilds)
        long capacity = getGeometryBufferSize();
        while (!GEOMETRY_BUFFER_CACHE.isEmpty()) {
            var cached = GEOMETRY_BUFFER_CACHE.remove(0);
            if (buffer == null && cached.size() == capacity) {
                buffer = cached;
            } else {
                Logger.info("noviux vram: freeing a cached geometry buffer of " + (cached.size() / (1024 * 1024)) + " MB (now " + (capacity / (1024 * 1024)) + " MB)");
                cached.free();//deleting the buffer also releases the pages of a sparse buffer
            }
        }
        if (buffer == null) {
            long driverMemory = -1;
            if (Capabilities.INSTANCE.canQueryGpuMemory) {
                driverMemory = Capabilities.INSTANCE.getFreeDedicatedGpuMemory();
            }

            glGetError();//Clear any errors
            if (!useSparseGeometry()) {//This hack makes it so it doesnt crash on renderdoc
                buffer = new GlBuffer(capacity, false);//Only do this if we are not on nvidia
                //TODO: FIXME: TEST, see if the issue is that we are trying to zero the entire buffer, try only zeroing increments
                // or dont zero it at all
            } else {
                Logger.info(FORCE_SPARSE_GEOMETRY ? "noviux: -Dnoviux.forceSparseGeometry=true, using the NVIDIA sparse buffer allocation path on this GPU (test)"
                        : "Running on nvidia, using workaround sparse buffer allocation");
            }
            int error = glGetError();
            if (error != GL_NO_ERROR || buffer == null) {
                if ((buffer == null || error == GL_OUT_OF_MEMORY) && Capabilities.INSTANCE.sparseBuffer) {
                    if (buffer != null) {
                        Logger.error("Failed to allocate geometry buffer, attempting workaround with sparse buffers");
                        buffer.free();
                    }
                    buffer = new GlBuffer(capacity, GL_SPARSE_STORAGE_BIT_ARB);
                    //buffer.zero();
                    error = glGetError();
                    if (error != GL_NO_ERROR) {
                        buffer.free();
                        throw new IllegalStateException("Unable to allocate geometry buffer using workaround, got gl error " + error + ". Failed to allocate buffer of size "+capacity);
                    }
                } else {
                    throw new IllegalStateException("Unable to allocate geometry buffer, got gl error " + error + ". Failed to allocate buffer of size "+capacity);
                }
            }
            String extra = "";
            if (driverMemory != -1) {
                extra = ", driver stated " + (driverMemory/(1024*1024)) + "Mb of free memory";
            }
            Logger.info("Allocated new geometry buffer: " + buffer.size() + ", isSparse: " + buffer.isSparse() + extra);
        }
        return buffer;
    }

    private static boolean VoxyConfig_isAuto(boolean lod) {
        var c = me.cortex.voxy.client.config.VoxyConfig.CONFIG;
        return (lod ? c.vramLodBudgetMb : c.vramShaderReserveMb) <= 0;
    }

    public static void giveBackGeometryBuffer(GlBuffer geometryBuffer) {
        GEOMETRY_BUFFER_CACHE.add(geometryBuffer);
    }

    private static long getGeometryBufferSize() {
        long geometryCapacity = Math.min((1L<<(64-Long.numberOfLeadingZeros(Capabilities.INSTANCE.ssboMaxSize-1)))<<1, 1L<<32)-1024/*(1L<<32)-1024*/;
        if (Capabilities.INSTANCE.isIntel) {
            geometryCapacity = Math.max(geometryCapacity, 1L<<30);//intel moment, force min 1gb
        }
        if (Capabilities.INSTANCE.isNvidia && ThreadUtils.isLinux) {
            geometryCapacity = Math.min(geometryCapacity, 2000L*1024L*1024L);//nvidia linux moment, force max 2gb heap
        }

        geometryCapacity = Math.max(512*1024*1024, geometryCapacity);//min of 512 mb

        //Noviux: the size comes from the VRAM settings (Noviux page: "VRAM for LODs" and "VRAM kept free for shaders & game", Auto = from the detected VRAM):
        // the LOD budget minus the fixed LOD allocations, and never so big that less than the shader/game reserve stays free
        // (replaces upstream's "free minus 1.5 GB" and the old fixed 1536 MB cap; -Dvoxy.geometryBufferSizeOverrideMB still overrides, min 512 MB)
        long freeNow = Capabilities.INSTANCE.canQueryGpuMemory ? Capabilities.INSTANCE.getFreeDedicatedGpuMemory() : -1;
        if (freeNow > 0) {
            //a cached (returned) geometry buffer still occupies memory but is about to be reused or freed: count it as free
            for (var cached : GEOMETRY_BUFFER_CACHE) freeNow += cached.size();
        }
        geometryCapacity = Math.max(512L * 1024 * 1024, Math.min(geometryCapacity, VramBudget.geometryCapacityBytes(freeNow)));
        Logger.info("Voxy geometry buffer capacity chosen: " + (geometryCapacity / (1024 * 1024)) + " MB (LOD budget " + VramBudget.lodBudgetMb() + " MB"
                + (VoxyConfig_isAuto(true) ? " auto" : "") + ", shader/game reserve " + VramBudget.shaderReserveMb() + " MB" + (VoxyConfig_isAuto(false) ? " auto" : "")
                + ", fixed LOD part " + VramBudget.fixedLodMb() + " MB, free now " + (freeNow < 0 ? "unknown" : (freeNow / (1024 * 1024)) + " MB") + ", detected VRAM " + VramBudget.detectedMb() + " MB)");
        //geometryCapacity = 1<<28;
        //geometryCapacity = 1<<30;//1GB test
        var override = System.getProperty("voxy.geometryBufferSizeOverrideMB", "");
        if (!override.isEmpty()) {
            geometryCapacity = Long.parseLong(override)*1024L*1024L;
        }
        return geometryCapacity;
    }
}
