package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;

/**
 * Viewport state and indirect mesh-task run buffers for MeshShaderBackend.
 */
public class MeshViewport extends Viewport<MeshViewport> {
    public static final long RUN_STRIDE_BYTES = 16L;

    public static final int REGION_FAR_OPAQUE = 0;
    public static final int REGION_NEAR_OPAQUE = 1;
    public static final int REGION_TEMPORAL_FAR = 2;
    public static final int REGION_TEMPORAL_NEAR = 3;
    public static final int REGION_TRANSLUCENT = 4;

    public static final int FAR_OPAQUE_BASE = 0;
    public static final int FAR_OPAQUE_CAP = 262_144;

    public static final int NEAR_OPAQUE_BASE = FAR_OPAQUE_BASE + FAR_OPAQUE_CAP;
    public static final int NEAR_OPAQUE_CAP = 131_072;

    public static final int TEMPORAL_FAR_BASE = NEAR_OPAQUE_BASE + NEAR_OPAQUE_CAP;
    public static final int TEMPORAL_FAR_CAP = 131_072;

    public static final int TEMPORAL_NEAR_BASE = TEMPORAL_FAR_BASE + TEMPORAL_FAR_CAP;
    public static final int TEMPORAL_NEAR_CAP = 65_536;

    public static final int TRANSLUCENT_BASE = TEMPORAL_NEAR_BASE + TEMPORAL_NEAR_CAP;
    public static final int TRANSLUCENT_CAP = 98_304;

    public static final int TOTAL_RUN_CAPACITY = TRANSLUCENT_BASE + TRANSLUCENT_CAP;

    public static final long CTRL_CULL_CMD_OFFSET = 32L;
    public static final long CTRL_TRANSLUCENT_DISPATCH_OFFSET = 52L;
    public static final long CTRL_DRAW_COUNT_BASE = 64L;
    public static final long CTRL_INDIRECT_CMD_BASE = 96L;
    public static final int MAX_CHUNKS_PER_REGION = 8;

    public final GlBuffer meshControlBuffer = new GlBuffer(1024).zero();
    public final GlBuffer meshRunBuffer = new GlBuffer(TOTAL_RUN_CAPACITY * RUN_STRIDE_BYTES).zero();
    public final GlBuffer indirectLookupBuffer = new GlBuffer(HierarchicalOcclusionTraverser.MAX_QUEUE_SIZE * 4L + 4L);
    public final GlBuffer visibilityBuffer;

    public MeshViewport(int maxSectionCount) {
        this.visibilityBuffer = new GlBuffer(maxSectionCount * 4L);
    }

    @Override
    protected void delete0() {
        super.delete0();
        this.visibilityBuffer.free();
        this.indirectLookupBuffer.free();
        this.meshRunBuffer.free();
        this.meshControlBuffer.free();
    }

    @Override
    public GlBuffer getRenderList() {
        return this.indirectLookupBuffer;
    }
}
