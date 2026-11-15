package me.cortex.voxy.seedgen.mixin;

import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.client.core.rendering.section.geometry.IGeometryData;

/** In SeedGen a mixin accessor on Voxy's render system; here a plain interface the render system is never cast to (callers fall back when the cast fails). */
public interface VoxyGeometryAccessor {
    IGeometryData voxyseedgen$geometry();
    AsyncNodeManager voxyseedgen$nodes();
}
