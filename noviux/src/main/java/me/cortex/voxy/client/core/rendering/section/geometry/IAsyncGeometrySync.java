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
}
