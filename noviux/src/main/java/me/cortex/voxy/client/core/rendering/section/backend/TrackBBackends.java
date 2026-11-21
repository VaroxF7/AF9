package me.cortex.voxy.client.core.rendering.section.backend;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.IrisVoxyRenderPipeline;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.backend.mdic.SuperBatchMDICBackend;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.section.geometry.IGeometryData;
import me.cortex.voxy.common.Logger;

/**
 * Track B: section backends, chosen with {@code -Dnoviux.backend=auto|legacy|meshamd|supermdic|visbuf} (default {@code auto}). Anything else (the default) returns null and
 * VoxyRenderSystem keeps the legacy {@code MDICSectionRenderer}. A stand-in until Track A's {@code BackendSelector} exists: the selection and
 * the fallback here are meant to move into it during integration.
 * <p>
 * Both backends are no-shader only (they draw with their own programs, which the Iris patching does not know); with a shader pack they log
 * once and the legacy backend is used. A failure while creating one (shader compile or link error) also falls back to the legacy backend.
 */
public final class TrackBBackends {
    private TrackBBackends() {}

    /** {@code auto} (default): the AMD mesh shader backend where it applies (see {@link #create}), the legacy renderer everywhere else. */
    public static final String BACKEND = System.getProperty("noviux.backend", "auto").trim().toLowerCase(java.util.Locale.ROOT);

    public static AbstractSectionRenderer<?, ?> create(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        if (BACKEND.equals("auto")) {
            return createForVendor(pipeline, modelStore, geometryData);
        }
        if (!BACKEND.equals("supermdic") && !BACKEND.equals("visbuf") && !BACKEND.equals("meshamd")) {
            return null;
        }
        if (pipeline instanceof IrisVoxyRenderPipeline || !(geometryData instanceof BasicSectionGeometryData geo)) {
            Logger.warn("noviux: -Dnoviux.backend=" + BACKEND + " only works without a shader pack, using the default backend");
            return null;
        }
        try {
            if (BACKEND.equals("meshamd")) {
                if (!me.cortex.voxy.client.core.gl.Capabilities.INSTANCE.extMeshShaders || me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshAmdBackend.drawFunction() == 0) {
                    Logger.warn("noviux: -Dnoviux.backend=meshamd needs GL_EXT_mesh_shader, which this driver does not expose; using the default backend");
                    return null;
                }
                return new me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshAmdBackend(pipeline, modelStore, geo);
            }
            if (BACKEND.equals("supermdic")) {
                return new SuperBatchMDICBackend(pipeline, modelStore, geo);
            }
            return createVisBuffer(pipeline, modelStore, geo);
        } catch (RuntimeException e) {
            Logger.error("noviux: backend " + BACKEND + " failed to start, using the default backend", e);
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
     *     <li><b>NVIDIA</b>: the NVIDIA path is Track A's {@code MeshShaderBackend} (GL_NV_mesh_shader), not on main yet; until it lands
     *     NVIDIA uses the legacy renderer. Plug it in at the marked line;</li>
     *     <li>anything else (Intel, Mesa without the extension, older drivers): legacy renderer.</li>
     * </ul>
     */
    private static AbstractSectionRenderer<?, ?> createForVendor(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        var caps = me.cortex.voxy.client.core.gl.Capabilities.INSTANCE;
        String vendor = caps.isAmd ? "AMD" : caps.isNvidia ? "NVIDIA" : caps.isIntel ? "Intel" : "other";
        if (pipeline instanceof IrisVoxyRenderPipeline || !(geometryData instanceof BasicSectionGeometryData geo)) {
            Logger.info("noviux: GPU " + vendor + ", shader pack active: default renderer");
            return null;
        }
        try {
            if (caps.isAmd && caps.extMeshShaders && me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshAmdBackend.drawFunction() != 0) {
                Logger.info("noviux: GPU AMD: AMD mesh shader renderer");
                return new me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshAmdBackend(pipeline, modelStore, geo);
            }
            if (caps.isNvidia) {
                //Track A: return the NVIDIA MeshShaderBackend here once it is on main
                Logger.info("noviux: GPU NVIDIA: default renderer (the NVIDIA mesh shader renderer is not merged yet)");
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
