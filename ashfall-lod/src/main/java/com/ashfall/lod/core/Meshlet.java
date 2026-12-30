package com.ashfall.lod.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Morton-ordered GPU meshlet containing up to 16 or 32 compact 8-byte quads.
 *
 * <p>GPU descriptor layout ({@code MeshletDesc} in {@code common_lod.glsl}, 64 bytes std430-aligned):
 * <pre>
 *   vec4 aabbMinAndLevel   (minX, minY, minZ, float(lodLevel))
 *   vec4 aabbMaxAndLayer   (maxX, maxY, maxZ, float(renderLayer))
 *   vec4 normalCone        (axisX, axisY, axisZ, cosCutoff; cosCutoff = -1.0 disables cone cull)
 *   uvec4 meta             (quadOffset, quadCount, sectionOriginPacked, faceMaskFlags)
 * </pre>
 */
public final class Meshlet {

    public static final int GPU_DESC_BYTES = 64;
    public static final int DEFAULT_MAX_QUADS = 32; // 128 vertices, 64 triangles -> Wave32 optimal

    private final long sectionKey;
    private final int renderLayer;
    private final int faceMask;
    private final float minX, minY, minZ;
    private final float maxX, maxY, maxZ;
    private final float coneAxisX, coneAxisY, coneAxisZ, coneCosCutoff;
    private final long[] quads;

    public Meshlet(
            long sectionKey,
            int renderLayer,
            int faceMask,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            float coneAxisX, float coneAxisY, float coneAxisZ, float coneCosCutoff,
            long[] quads
    ) {
        if (quads.length == 0 || quads.length > 32) {
            throw new IllegalArgumentException("Meshlet quad count must be in [1..32], got " + quads.length);
        }
        this.sectionKey = sectionKey;
        this.renderLayer = renderLayer;
        this.faceMask = faceMask;
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
        this.coneAxisX = coneAxisX;
        this.coneAxisY = coneAxisY;
        this.coneAxisZ = coneAxisZ;
        this.coneCosCutoff = coneCosCutoff;
        this.quads = quads;
    }

    public long sectionKey() {
        return sectionKey;
    }

    public int lodLevel() {
        return SectionKey.level(sectionKey);
    }

    public int renderLayer() {
        return renderLayer;
    }

    public int faceMask() {
        return faceMask;
    }

    public int quadCount() {
        return quads.length;
    }

    public long[] quads() {
        return quads;
    }

    public float minX() { return minX; }
    public float minY() { return minY; }
    public float minZ() { return minZ; }
    public float maxX() { return maxX; }
    public float maxY() { return maxY; }
    public float maxZ() { return maxZ; }
    public float coneAxisX() { return coneAxisX; }
    public float coneAxisY() { return coneAxisY; }
    public float coneAxisZ() { return coneAxisZ; }
    public float coneCosCutoff() { return coneCosCutoff; }

    /**
     * Serializes the 64-byte {@code MeshletDesc} directly into a little-endian GPU staging buffer.
     */
    public void writeGpuDescriptor(ByteBuffer out, int quadBufferOffset, int sectionMetadataIndex) {
        if (out.order() != ByteOrder.LITTLE_ENDIAN) {
            throw new IllegalArgumentException("GPU descriptor buffer must be LITTLE_ENDIAN");
        }
        out.putFloat(minX);
        out.putFloat(minY);
        out.putFloat(minZ);
        out.putFloat((float) SectionKey.level(sectionKey));

        out.putFloat(maxX);
        out.putFloat(maxY);
        out.putFloat(maxZ);
        out.putFloat((float) renderLayer);

        out.putFloat(coneAxisX);
        out.putFloat(coneAxisY);
        out.putFloat(coneAxisZ);
        out.putFloat(coneCosCutoff);

        out.putInt(quadBufferOffset);
        out.putInt(quads.length);
        out.putInt(sectionMetadataIndex);
        out.putInt(faceMask);
    }

    /**
     * Writes all packed 8-byte quads in this meshlet into a little-endian GPU buffer.
     */
    public void writeQuads(ByteBuffer out) {
        for (long q : quads) {
            out.putLong(q);
        }
    }
}
