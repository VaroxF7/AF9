package me.cortex.voxy.client.core.rendering.section.backend;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.geometry.IGeometryData;

/**
 * Backwards-compatible shim delegating all backend selection to {@link BackendSelector}.
 */
public final class TrackBBackends {
    private TrackBBackends() {}

    public static final String BACKEND = System.getProperty("noviux.backend", "auto").trim().toLowerCase(java.util.Locale.ROOT);

    public static AbstractSectionRenderer<?, ?> create(AbstractRenderPipeline pipeline, ModelStore modelStore, IGeometryData geometryData) {
        return BackendSelector.create(pipeline, modelStore, geometryData);
    }
}
