package me.cortex.voxy.client.core.rendering.section.backend;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.IrisVoxyRenderPipeline;
import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.backend.mdic.CleanMDICBackend;
import me.cortex.voxy.client.core.rendering.section.backend.mdic.SuperBatchMDICBackend;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.ExtMeshShaderDispatch;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshAmdBackend;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshShaderBackend;
import me.cortex.voxy.client.core.rendering.section.backend.visbuf.DirectVisBufferBackend;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.section.geometry.IGeometryData;
import me.cortex.voxy.common.Logger;

import java.util.Locale;

/**
 * Unified backend selector across NVIDIA RTX (GL_NV_mesh_shader), AMD RDNA (GL_EXT_mesh_shader),
 * SuperBatch MDIC, DirectVisBuffer, and CleanMDICBackend fallback.
 * Controlled via {@code -Dnoviux.backend=auto|mesh|meshamd|supermdic|visbuf|legacy}.
 */
public final class BackendSelector {
    public enum BackendMode {
        AUTO,
        MESH,
        MESH_AMD,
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
            case "meshamd" -> BackendMode.MESH_AMD;
            case "visbuf" -> BackendMode.VISBUF;
            case "supermdic" -> BackendMode.SUPERMDIC;
            case "legacy" -> BackendMode.LEGACY;
            default -> BackendMode.AUTO;
        };
    }

    /**
     * Pure vendor/capability routing helper (unit-testable without an active GL context).
     */
    public static BackendMode selectAutoMode(
            boolean isNvidia,
            boolean isAmd,
            boolean nvMeshAvailable,
            boolean extMeshAvailable,
            boolean shaderPackActive
    ) {
        if (isNvidia && nvMeshAvailable) {
            // MeshShaderBackend supports both NormalRenderPipeline and Iris/Neovis shader packs
            return BackendMode.MESH;
        }
        if (isAmd && extMeshAvailable && !shaderPackActive) {
            return BackendMode.MESH_AMD;
        }
        if (!isAmd && nvMeshAvailable) {
            return BackendMode.MESH;
        }
        return BackendMode.LEGACY;
    }

    public static AbstractSectionRenderer<?, ?> create(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        BasicSectionGeometryData basicGeo = (BasicSectionGeometryData) geometryData;
        BackendMode requested = parseMode(System.getProperty("noviux.backend"));
        boolean shaderPack = pipeline instanceof IrisVoxyRenderPipeline;
        var caps = Capabilities.INSTANCE;

        boolean nvMesh = ExtMeshShaderDispatch.isNvMeshShaderAvailable();
        boolean extMesh = caps.extMeshShaders && MeshAmdBackend.drawFunction() != 0;

        BackendMode effective = requested == BackendMode.AUTO
                ? selectAutoMode(caps.isNvidia, caps.isAmd, nvMesh, extMesh, shaderPack)
                : requested;

        if (shaderPack && (effective == BackendMode.MESH_AMD || effective == BackendMode.SUPERMDIC || effective == BackendMode.VISBUF)) {
            Logger.warn("noviux: backend " + effective + " is no-shader only; falling back to CleanMDICBackend");
            effective = BackendMode.LEGACY;
        }

        if (effective == BackendMode.MESH) {
            if (!nvMesh && !ExtMeshShaderDispatch.isExtMeshShaderAvailable()) {
                Logger.warn("-Dnoviux.backend=mesh requested, but neither GL_NV_mesh_shader nor GL_EXT_mesh_shader is available ("
                        + ExtMeshShaderDispatch.summary() + "); falling back to CleanMDICBackend");
            } else {
                try {
                    Logger.info("noviux: selecting MeshShaderBackend (" + (nvMesh ? "NV" : "EXT") + ", shaderPack=" + shaderPack + ")");
                    return new MeshShaderBackend(pipeline, modelStore, basicGeo);
                } catch (Throwable t) {
                    Logger.error("MeshShaderBackend initialization failed, falling back to CleanMDICBackend", t);
                }
            }
        } else if (effective == BackendMode.MESH_AMD) {
            if (!extMesh) {
                Logger.warn("-Dnoviux.backend=meshamd requested, but GL_EXT_mesh_shader is unavailable; falling back to CleanMDICBackend");
            } else {
                try {
                    Logger.info("noviux: selecting MeshAmdBackend (EXT, RDNA Wave64/perlane)");
                    return new MeshAmdBackend(pipeline, modelStore, basicGeo);
                } catch (Throwable t) {
                    Logger.error("MeshAmdBackend initialization failed, falling back to CleanMDICBackend", t);
                }
            }
        } else if (effective == BackendMode.SUPERMDIC) {
            try {
                Logger.info("noviux: selecting SuperBatchMDICBackend");
                return new SuperBatchMDICBackend(pipeline, modelStore, basicGeo);
            } catch (Throwable t) {
                Logger.error("SuperBatchMDICBackend initialization failed, falling back to CleanMDICBackend", t);
            }
        } else if (effective == BackendMode.VISBUF) {
            try {
                Logger.info("noviux: selecting DirectVisBufferBackend");
                return new DirectVisBufferBackend(pipeline, modelStore, basicGeo);
            } catch (Throwable t) {
                Logger.error("DirectVisBufferBackend initialization failed, falling back to CleanMDICBackend", t);
            }
        }

        Logger.info("noviux: selecting CleanMDICBackend");
        return new CleanMDICBackend(pipeline, modelStore, basicGeo);
    }
}
