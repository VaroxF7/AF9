package me.cortex.voxy.client.core.rendering.section.backend.mdic;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.MDICSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;

import java.util.List;

/**
 * Clean OpenGL 4.6 Core MDIC fallback wrapper leaving MDICSectionRenderer untouched for Track B compatibility.
 */
public class CleanMDICBackend extends MDICSectionRenderer {
    public CleanMDICBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Backend: CleanMDIC (GL 4.6 Core)");
    }
}
