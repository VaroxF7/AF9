package me.cortex.voxy.client.core.rendering.section.backend;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.backend.mdic.CleanMDICBackend;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.ExtMeshShaderDispatch;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshShaderBackend;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.section.geometry.IGeometryData;
import me.cortex.voxy.common.Logger;

import java.util.Locale;

/**
 * Selects the optimal section render backend based on hardware extensions and -Dnoviux.backend override,
 * with automatic fallback to CleanMDICBackend if a specialized backend fails to initialize.
 */
public final class BackendSelector {
    public enum BackendMode {
        AUTO,
        MESH,
        VISBUF,
        SUPERMDIC,
        LEGACY
    }

    private BackendSelector() {}

    public static BackendMode parseMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return BackendMode.AUTO;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "mesh" -> BackendMode.MESH;
            case "visbuf" -> BackendMode.VISBUF;
            case "supermdic" -> BackendMode.SUPERMDIC;
            case "legacy" -> BackendMode.LEGACY;
            default -> BackendMode.AUTO;
        };
    }

    public static AbstractSectionRenderer<?, ?> create(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        BasicSectionGeometryData basicGeo = (BasicSectionGeometryData) geometryData;
        BackendMode mode = parseMode(System.getProperty("noviux.backend"));

        boolean wantMesh = switch (mode) {
            case MESH -> ExtMeshShaderDispatch.isAvailable();
            case AUTO -> ExtMeshShaderDispatch.isNvMeshShaderAvailable() || ExtMeshShaderDispatch.isExtMeshShaderAvailable();
            case VISBUF, SUPERMDIC, LEGACY -> false;
        };

        if (mode == BackendMode.MESH && !wantMesh) {
            Logger.warn("-Dnoviux.backend=mesh requested, but neither GL_NV_mesh_shader nor GL_EXT_mesh_shader is available ("
                    + ExtMeshShaderDispatch.summary() + "); falling back to CleanMDICBackend");
        }

        if (wantMesh) {
            try {
                return new MeshShaderBackend(pipeline, modelStore, basicGeo);
            } catch (Throwable t) {
                Logger.error("MeshShaderBackend initialization failed, falling back to CleanMDICBackend", t);
            }
        }

        return new CleanMDICBackend(pipeline, modelStore, basicGeo);
    }
}
