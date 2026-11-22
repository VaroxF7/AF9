package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;

/**
 * Viewport state and indirect 32-run mesh-task buffers for MeshShaderBackend.
 * Splits opaque & temporal geometry into Near, Far-Solid (hardware Early-Z), and Far-Cutout regions.
 */
public class MeshViewport extends Viewport<MeshViewport> {
    public static final long RUN_STRIDE_BYTES = 16L;

    public static final int REGION_FAR_SOLID_OPAQUE = 0;
    public static final int REGION_FAR_CUTOUT_OPAQUE = 1;
    public static final int REGION_NEAR_OPAQUE = 2;
    public static final int REGION_TEMPORAL_FAR_SOLID = 3;
    public static final int REGION_TEMPORAL_FAR_CUTOUT = 4;
    public static final int REGION_TEMPORAL_NEAR = 5;
    public static final int REGION_TRANSLUCENT = 6;

    // All capacities are exact multiples of 32 for 32-run Warp32 task batching
    public static final int FAR_SOLID_BASE = 0;
    public static final int FAR_SOLID_CAP = 262_144;

    public static final int FAR_CUTOUT_BASE = FAR_SOLID_BASE + FAR_SOLID_CAP;
    public static final int FAR_CUTOUT_CAP = 131_072;

    public static final int NEAR_OPAQUE_BASE = FAR_CUTOUT_BASE + FAR_CUTOUT_CAP;
    public static final int NEAR_OPAQUE_CAP = 131_072;

    public static final int TEMPORAL_FAR_SOLID_BASE = NEAR_OPAQUE_BASE + NEAR_OPAQUE_CAP;
    public static final int TEMPORAL_FAR_SOLID_CAP = 131_072;

    public static final int TEMPORAL_FAR_CUTOUT_BASE = TEMPORAL_FAR_SOLID_BASE + TEMPORAL_FAR_SOLID_CAP;
    public static final int TEMPORAL_FAR_CUTOUT_CAP = 65_536;

    public static final int TEMPORAL_NEAR_BASE = TEMPORAL_FAR_CUTOUT_BASE + TEMPORAL_FAR_CUTOUT_CAP;
    public static final int TEMPORAL_NEAR_CAP = 65_536;

    public static final int TRANSLUCENT_BASE = TEMPORAL_NEAR_BASE + TEMPORAL_NEAR_CAP;
    public static final int TRANSLUCENT_CAP = 98_304;

    public static final int TOTAL_RUN_CAPACITY = TRANSLUCENT_BASE + TRANSLUCENT_CAP;

    public static final long CTRL_CULL_CMD_OFFSET = 48L;
    public static final long CTRL_TRANSLUCENT_DISPATCH_OFFSET = 68L;
    public static final long CTRL_DRAW_COUNT_BASE = 80L;
    public static final long CTRL_INDIRECT_CMD_BASE = 112L;
    public static final int MAX_CHUNKS_PER_REGION = 4;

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
