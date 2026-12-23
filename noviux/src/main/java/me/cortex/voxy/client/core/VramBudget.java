package me.cortex.voxy.client.core;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.model.ModelFactory;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.common.Logger;

/**
 * Local port: how video memory is split between the LOD renderer and everything else (shader pack render targets and shadow maps, the game's textures).
 * <ul>
 *   <li>LOD budget: everything the LOD renderer allocates on the GPU (geometry buffer, model texture atlas, node/command buffers). Only the geometry
 *   buffer is sizeable, it gets the budget minus the fixed part. A bigger budget lets more LOD terrain stay resident, it never changes how LODs look.</li>
 *   <li>Shader/game reserve: video memory that is always left free when the LOD geometry buffer is allocated.</li>
 * </ul>
 * Both settings are in MB, 0 = Auto (sized from the detected VRAM). Changes apply when the LOD renderer is rebuilt (done right away by the options page).
 */
public final class VramBudget {
    private VramBudget() {}

    private static final long MB = 1024L * 1024L;

    /** the LOD renderer's fixed allocations besides the geometry buffer: model texture atlas (RGBA8 with mips) + node, command and upload buffers */
    public static long fixedLodBytes() {
        long w = ModelFactory.MODEL_TEXTURE_SIZE * 3L * ModelStore.ATLAS_COLUMNS, h = (long) RenderResourceReuse.ATLAS_ROW_HEIGHT * ModelStore.INITIAL_ATLAS_ROWS;
        long atlas = w * h * 4L * 4L / 3L;//full mip chain is about 4/3 of level 0
        return atlas + 192L * MB;
    }

    /** what the atlas took before it could grow (256 rows at once): the auto budget no longer spends it */
    private static final long SAVED_ATLAS_MB = 448;

    public static int fixedLodMb() {
        return (int) (fixedLodBytes() / MB);
    }

    private static long detectedTotalMb = Long.MIN_VALUE;
    private static String detectedHow = "unknown";

    /** total video memory of the GPU in MB (NVIDIA: NVX dedicated total, AMD on Windows: WGL_AMD_gpu_association, else what was free at startup), -1 if unknown */
    public static long detectedMb() {
        if (detectedTotalMb != Long.MIN_VALUE) return detectedTotalMb;
        long mb = -1;
        try {
            var caps = Capabilities.INSTANCE;
            if (caps.canQueryGpuMemory && !caps.useAtiMeminfo && caps.totalDedicatedMemory > 0) {
                mb = caps.totalDedicatedMemory / MB;
                detectedHow = "NVIDIA dedicated memory";
            }
            if (mb <= 0) {
                long amd = amdTotalMb();
                if (amd > 0) {
                    mb = amd;
                    detectedHow = "AMD GPU memory";
                }
            }
            if (mb <= 0 && caps.totalDedicatedMemory > 0) {
                mb = caps.totalDedicatedMemory / MB;
                detectedHow = "free at startup";
            }
        } catch (Throwable t) {
            Logger.error("noviux vram: detection failed", t);
        }
        detectedTotalMb = mb;
        Logger.info("noviux vram: detected " + mb + " MB (" + detectedHow + "), auto LOD budget " + autoLodBudgetMb() + " MB, auto shader/game reserve " + autoShaderReserveMb() + " MB, fixed LOD part " + fixedLodMb() + " MB");
        return mb;
    }

    public static String detectedHow() {
        detectedMb();
        return detectedHow;
    }

    private static long amdTotalMb() {
        try {
            var wgl = org.lwjgl.opengl.GL.getCapabilitiesWGL();
            if (wgl == null || !wgl.WGL_AMD_gpu_association) return -1;
            var ids = org.lwjgl.BufferUtils.createIntBuffer(8);
            int n = org.lwjgl.opengl.WGLAMDGPUAssociation.wglGetGPUIDsAMD(ids);
            long best = -1;
            for (int i = 0; i < Math.min(n, 8); i++) {
                var data = org.lwjgl.BufferUtils.createIntBuffer(1);
                //WGL_GPU_RAM_AMD (MB)
                if (org.lwjgl.opengl.WGLAMDGPUAssociation.wglGetGPUInfoAMD(ids.get(i), 0x21A3, org.lwjgl.opengl.GL11C.GL_UNSIGNED_INT, data) > 0) {
                    best = Math.max(best, Integer.toUnsignedLong(data.get(0)));
                }
            }
            return best;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Auto shader/game reserve: a quarter of the VRAM, at least 2 GB */
    public static int autoShaderReserveMb() {
        long d = detectedMb();
        if (d <= 0) return 2048;
        return (int) Math.max(2048, d / 4);
    }

    /**
     * Auto LOD budget: a quarter of the VRAM less what the growing texture atlas saves, with a geometry buffer of at least 1536 MB and at most 4 GB.
     * An unknown card (no memory query: Intel, some Mesa drivers) is often one that shares the system's memory, it gets a 1 GB geometry buffer
     * (sections no longer take up to 8 KB more than they need, so it holds more terrain than 1 GB did before).
     */
    public static int autoLodBudgetMb() {
        return autoLodBudgetMb(detectedMb(), fixedLodMb());
    }

    static int autoLodBudgetMb(long detectedMb, int fixedMb) {
        if (detectedMb <= 0) return 1024 + fixedMb;
        return (int) Math.max(1536 + fixedMb, Math.min(4096 + fixedMb, detectedMb / 4 - SAVED_ATLAS_MB));
    }

    public static int lodBudgetMb() {
        int v = VoxyConfig.CONFIG.vramLodBudgetMb;
        return v > 0 ? v : autoLodBudgetMb();
    }

    public static int shaderReserveMb() {
        int v = VoxyConfig.CONFIG.vramShaderReserveMb;
        return v > 0 ? v : autoShaderReserveMb();
    }

    /**
     * Geometry buffer size from the settings: the LOD budget minus the fixed LOD part, and never so big that less than the shader/game reserve stays free.
     * @param freeNowBytes free video memory right now, -1 if unknown
     */
    public static long geometryCapacityBytes(long freeNowBytes) {
        long capacity = lodBudgetMb() * MB - fixedLodBytes();
        if (freeNowBytes > 0) {
            capacity = Math.min(capacity, freeNowBytes - shaderReserveMb() * MB);
        }
        //whole 64 MB steps: small changes of the free memory between rebuilds must not change the size (a cached buffer of the same size is reused)
        capacity = (capacity / (64L * MB)) * (64L * MB);
        return Math.max(512L * MB, capacity);
    }
}
