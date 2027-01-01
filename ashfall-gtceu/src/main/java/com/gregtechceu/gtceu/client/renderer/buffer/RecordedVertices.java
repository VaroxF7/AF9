package com.gregtechceu.gtceu.client.renderer.buffer;

import com.mojang.blaze3d.vertex.VertexConsumer;

import java.util.Arrays;

/**
 * Remembers vertices so they can be written into another buffer later.
 */
final class RecordedVertices implements VertexConsumer {

    private static final int COLOR = 1, UV0 = 2, UV1 = 4, UV2 = 8, NORMAL = 16, LINE_WIDTH = 32;
    private static final int FLOATS = 9, INTS = 6;

    // x, y, z, u, v, normal x, normal y, normal z, line width
    private float[] floats = new float[64 * FLOATS];
    // written elements, color, overlay u, overlay v, light u, light v
    private int[] ints = new int[64 * INTS];
    /** How many vertices there are, and where the last one starts in both arrays. */
    private int count, f, i;

    boolean isEmpty() {
        return count == 0;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        f = count * FLOATS;
        i = count * INTS;
        count++;
        if (f == floats.length) {
            // a fastutil list grows to the exact size asked for: a copy of everything for each vertex
            floats = Arrays.copyOf(floats, f * 2);
            ints = Arrays.copyOf(ints, i * 2);
        }
        floats[f] = x;
        floats[f + 1] = y;
        floats[f + 2] = z;
        return this;
    }

    private void mark(int element) {
        ints[i] = ints[i] | element;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        return setColor((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF));
    }

    @Override
    public VertexConsumer setColor(int argb) {
        mark(COLOR);
        ints[i + 1] = argb;
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        mark(UV0);
        floats[f + 3] = u;
        floats[f + 4] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        mark(UV1);
        ints[i + 2] = u;
        ints[i + 3] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        mark(UV2);
        ints[i + 4] = u;
        ints[i + 5] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv3(float u, float v) {
        // only used by the game's own render types
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        mark(NORMAL);
        floats[f + 5] = x;
        floats[f + 6] = y;
        floats[f + 7] = z;
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        mark(LINE_WIDTH);
        floats[f + 8] = width;
        return this;
    }

    void replay(VertexConsumer buffer) {
        for (int f = 0, i = 0; i < count * INTS; f += FLOATS, i += INTS) {
            int written = ints[i];
            buffer.addVertex(floats[f], floats[f + 1], floats[f + 2]);
            if ((written & COLOR) != 0) buffer.setColor(ints[i + 1]);
            if ((written & UV0) != 0) buffer.setUv(floats[f + 3], floats[f + 4]);
            if ((written & UV1) != 0) buffer.setUv1(ints[i + 2], ints[i + 3]);
            if ((written & UV2) != 0) buffer.setUv2(ints[i + 4], ints[i + 5]);
            if ((written & NORMAL) != 0) {
                buffer.setNormal(floats[f + 5], floats[f + 6], floats[f + 7]);
            }
            if ((written & LINE_WIDTH) != 0) buffer.setLineWidth(floats[f + 8]);
        }
    }
}
