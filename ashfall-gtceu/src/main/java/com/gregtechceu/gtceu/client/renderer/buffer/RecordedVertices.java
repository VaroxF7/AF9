package com.gregtechceu.gtceu.client.renderer.buffer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;

/**
 * Remembers vertices so they can be written into another buffer later.
 */
final class RecordedVertices implements VertexConsumer {

    private static final int COLOR = 1, UV0 = 2, UV1 = 4, UV2 = 8, NORMAL = 16, LINE_WIDTH = 32;
    private static final int FLOATS = 9, INTS = 6;

    // x, y, z, u, v, normal x, normal y, normal z, line width
    private final FloatArrayList floats = new FloatArrayList();
    // written elements, color, overlay u, overlay v, light u, light v
    private final IntArrayList ints = new IntArrayList();
    private int f, i;

    boolean isEmpty() {
        return ints.isEmpty();
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        f = floats.size();
        i = ints.size();
        floats.size(f + FLOATS);
        ints.size(i + INTS);
        floats.set(f, x);
        floats.set(f + 1, y);
        floats.set(f + 2, z);
        return this;
    }

    private void mark(int element) {
        ints.set(i, ints.getInt(i) | element);
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        return setColor((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF));
    }

    @Override
    public VertexConsumer setColor(int argb) {
        mark(COLOR);
        ints.set(i + 1, argb);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        mark(UV0);
        floats.set(f + 3, u);
        floats.set(f + 4, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        mark(UV1);
        ints.set(i + 2, u);
        ints.set(i + 3, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        mark(UV2);
        ints.set(i + 4, u);
        ints.set(i + 5, v);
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
        floats.set(f + 5, x);
        floats.set(f + 6, y);
        floats.set(f + 7, z);
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        mark(LINE_WIDTH);
        floats.set(f + 8, width);
        return this;
    }

    void replay(VertexConsumer buffer) {
        for (int f = 0, i = 0; i < ints.size(); f += FLOATS, i += INTS) {
            int written = ints.getInt(i);
            buffer.addVertex(floats.getFloat(f), floats.getFloat(f + 1), floats.getFloat(f + 2));
            if ((written & COLOR) != 0) buffer.setColor(ints.getInt(i + 1));
            if ((written & UV0) != 0) buffer.setUv(floats.getFloat(f + 3), floats.getFloat(f + 4));
            if ((written & UV1) != 0) buffer.setUv1(ints.getInt(i + 2), ints.getInt(i + 3));
            if ((written & UV2) != 0) buffer.setUv2(ints.getInt(i + 4), ints.getInt(i + 5));
            if ((written & NORMAL) != 0) {
                buffer.setNormal(floats.getFloat(f + 5), floats.getFloat(f + 6), floats.getFloat(f + 7));
            }
            if ((written & LINE_WIDTH) != 0) buffer.setLineWidth(floats.getFloat(f + 8));
        }
    }
}
