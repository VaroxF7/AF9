package com.gregtechceu.gtceu.client.util.quad.transformers;

import net.neoforged.neoforge.client.model.quad.MutableQuad;

import org.joml.Vector3f;

/**
 * Remembers how a parallelogram shaped quad maps positions to texture coordinates, so that its corners can be moved
 * without distorting the texture.
 */
public final class QuadUvMapping {

    private final Vector3f origin;
    /** Dual vectors: the dot product with {@code position - origin} gives the way along the quad's two edges. */
    private final Vector3f dual1, dual2;
    private final float u0, v0, u1, v1, u2, v2;

    private QuadUvMapping(Vector3f origin, Vector3f dual1, Vector3f dual2,
                          float u0, float v0, float u1, float v1, float u2, float v2) {
        this.origin = origin;
        this.dual1 = dual1;
        this.dual2 = dual2;
        this.u0 = u0;
        this.v0 = v0;
        this.u1 = u1;
        this.v1 = v1;
        this.u2 = u2;
        this.v2 = v2;
    }

    public static QuadUvMapping of(MutableQuad quad) {
        Vector3f origin = new Vector3f(quad.x(0), quad.y(0), quad.z(0));
        Vector3f edge1 = new Vector3f(quad.x(1), quad.y(1), quad.z(1)).sub(origin);
        Vector3f edge2 = new Vector3f(quad.x(3), quad.y(3), quad.z(3)).sub(origin);
        float d11 = edge1.dot(edge1), d12 = edge1.dot(edge2), d22 = edge2.dot(edge2);
        float determinant = d11 * d22 - d12 * d12;
        Vector3f dual1 = new Vector3f(), dual2 = new Vector3f();
        if (determinant > 1.0E-12f) {
            dual1.set(edge1).mul(d22).sub(new Vector3f(edge2).mul(d12)).div(determinant);
            dual2.set(edge2).mul(d11).sub(new Vector3f(edge1).mul(d12)).div(determinant);
        }
        return new QuadUvMapping(origin, dual1, dual2,
                quad.u(0), quad.v(0),
                quad.u(1) - quad.u(0), quad.v(1) - quad.v(0),
                quad.u(3) - quad.u(0), quad.v(3) - quad.v(0));
    }

    /** Sets the texture coordinates of all corners to what the original quad showed at their position. */
    public void apply(MutableQuad quad) {
        for (int i = 0; i < 4; i++) {
            apply(quad, i);
        }
    }

    public void apply(MutableQuad quad, int vertex) {
        Vector3f offset = new Vector3f(quad.x(vertex), quad.y(vertex), quad.z(vertex)).sub(this.origin);
        float a = offset.dot(this.dual1), b = offset.dot(this.dual2);
        quad.setUv(vertex, this.u0 + a * this.u1 + b * this.u2, this.v0 + a * this.v1 + b * this.v2);
    }
}
