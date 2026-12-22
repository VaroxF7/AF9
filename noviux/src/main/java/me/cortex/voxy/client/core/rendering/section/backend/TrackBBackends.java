package me.cortex.voxy.client.core.rendering.section.backend;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.IrisVoxyRenderPipeline;
import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.backend.mdic.SuperBatchMDICBackend;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshAmdBackend;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshNvBackend;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.section.geometry.IGeometryData;
import me.cortex.voxy.common.Logger;

/**
 * Section backends, chosen by the "LOD renderer" setting or {@code -Dnoviux.backend=auto|legacy|meshamd|meshnv|supermdic|visbuf}, which wins over the setting.
 * Null means that VoxyRenderSystem keeps the {@code MDICSectionRenderer} every card can run.
 * <p>
 * All of them are no-shader only (they draw with their own programs, which the Iris patching does not know); with a shader pack they log
 * once and the legacy backend is used. A failure while creating one (shader compile or link error) also falls back to the legacy backend.
 */
public final class TrackBBackends {
    private TrackBBackends() {}

    private static final String FORCED = System.getProperty("noviux.backend", "").trim().toLowerCase(java.util.Locale.ROOT);

    /** What the player can choose; everything else is for development. */
    public enum Choice {
        /** the best one that is proven on the card */
        AUTO,
        /** the one for every card */
        STANDARD,
        /** mesh shaders of the card's maker, also where they are not proven yet */
        MESH_SHADERS
    }

    private static String wanted() {
        if (!FORCED.isEmpty()) return FORCED;
        var choice = me.cortex.voxy.client.config.VoxyConfig.CONFIG.lodRenderer;
        if (choice == Choice.STANDARD) return "legacy";
        if (choice == Choice.MESH_SHADERS) return Capabilities.INSTANCE.isNvidia ? "meshnv" : "meshamd";
        return "auto";
    }

    public static AbstractSectionRenderer<?, ?> create(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        String backend = wanted();
        if (backend.equals("auto")) {
            return createForVendor(pipeline, modelStore, geometryData);
        }
        if (!backend.equals("supermdic") && !backend.equals("visbuf") && !backend.equals("meshamd") && !backend.equals("meshnv")) {
            Logger.info("noviux: standard LOD renderer (" + backend + ")");
            return null;
        }
        if (pipeline instanceof IrisVoxyRenderPipeline || !(geometryData instanceof BasicSectionGeometryData geo)) {
            Logger.warn("noviux: the LOD renderer " + backend + " only works without a shader pack, using the standard one");
            return null;
        }
        try {
            if (backend.equals("meshamd")) {
                if (!Capabilities.INSTANCE.extMeshShaders || MeshAmdBackend.drawFunction() == 0) {
                    Logger.warn("noviux: mesh shaders need GL_EXT_mesh_shader, which this driver does not have; using the standard renderer");
                    return null;
                }
                return new MeshAmdBackend(pipeline, modelStore, geo);
            }
            if (backend.equals("meshnv")) {
                if (!Capabilities.INSTANCE.meshShaders) {
                    Logger.warn("noviux: mesh shaders need GL_NV_mesh_shader (GTX 16, RTX), which this card does not have; using the standard renderer");
                    return null;
                }
                return new MeshNvBackend(pipeline, modelStore, geo);
            }
            if (backend.equals("supermdic")) {
                return new SuperBatchMDICBackend(pipeline, modelStore, geo);
            }
            return createVisBuffer(pipeline, modelStore, geo);
        } catch (RuntimeException e) {
            Logger.error("noviux: the LOD renderer " + backend + " failed to start, using the standard one", e);
            return null;
        }
    }

    private static AbstractSectionRenderer<?, ?> createVisBuffer(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geo) {
        return new me.cortex.voxy.client.core.rendering.section.backend.visbuf.DirectVisBufferBackend(pipeline, modelStore, geo);
    }

    /**
     * Default ({@code auto}): picks the renderer for the GPU vendor. Shader packs always keep the legacy renderer (the vendor paths draw
     * with their own programs, which Iris patching does not know), and so does any path that fails to start.
     * <ul>
     *     <li><b>AMD</b> with GL_EXT_mesh_shader: {@code MeshAmdBackend} (Wave-tuned EXT mesh shaders, perlane layout);</li>
     *     <li><b>NVIDIA</b>: {@code MeshNvBackend} (GL_NV_mesh_shader) exists but has not drawn a picture on such a card yet, so it has to be chosen in the settings;</li>
     *     <li>anything else (Intel, Mesa without the extension, older drivers): legacy renderer.</li>
     * </ul>
     */
    private static AbstractSectionRenderer<?, ?> createForVendor(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        var caps = Capabilities.INSTANCE;
        String vendor = caps.isAmd ? "AMD" : caps.isNvidia ? "NVIDIA" : caps.isIntel ? "Intel" : "other";
        if (pipeline instanceof IrisVoxyRenderPipeline || !(geometryData instanceof BasicSectionGeometryData geo)) {
            Logger.info("noviux: GPU " + vendor + ", shader pack active: default renderer");
            return null;
        }
        try {
            if (caps.isAmd && caps.extMeshShaders && MeshAmdBackend.drawFunction() != 0) {
                Logger.info("noviux: GPU AMD: AMD mesh shader renderer");
                return new MeshAmdBackend(pipeline, modelStore, geo);
            }
            if (caps.isNvidia) {
                Logger.info("noviux: GPU NVIDIA: standard renderer (setting LOD renderer = Mesh shaders tries the Nvidia one)");
                return null;
            }
        } catch (RuntimeException e) {
            Logger.error("noviux: the " + vendor + " renderer failed to start, using the default renderer", e);
            return null;
        }
        Logger.info("noviux: GPU " + vendor + (caps.isAmd ? " without GL_EXT_mesh_shader" : "") + ": default renderer");
        return null;
    }
}
