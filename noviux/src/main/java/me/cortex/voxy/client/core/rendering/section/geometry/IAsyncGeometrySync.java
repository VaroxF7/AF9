package me.cortex.voxy.client.core.rendering.section.geometry;

import me.cortex.voxy.client.core.gl.GlBuffer;

/**
 * Contract for render-thread section geometry stores synchronized by AsyncNodeManager.
 */
public interface IAsyncGeometrySync extends IGeometryData {
    int getMaxSectionCount();

    long getGeometryCapacityBytes();

    void setSectionCount(int count);

    void ensureAccessable(int maxElementAccess);

    GlBuffer getGeometryBuffer();

    GlBuffer getMetadataBuffer();

    /** Parallel 30-bit quantized local AABB per 32-quad aligned block (4 B per 256 B of geometry = 1.56% VRAM). */
    GlBuffer getMeshletAabbBuffer();
}
