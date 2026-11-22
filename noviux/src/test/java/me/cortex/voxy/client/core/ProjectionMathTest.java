package me.cortex.voxy.client.core;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectionMathTest {

    @Test
    void extractsCleanPerspectiveAndSwapsNearFar() {
        Matrix4f vanilla = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 512.0f);
        Matrix4f lod = VoxyRenderSystem.computeAnalyticalProjection(vanilla, 0.05f, 512.0f, 16.0f, 48000.0f);

        assertEquals(vanilla.m00(), lod.m00(), 1e-5f);
        assertEquals(vanilla.m11(), lod.m11(), 1e-5f);

        // Point at near=16 maps to NDC z = -1; point at far=48000 maps to NDC z = +1
        Vector4f nearPt = lod.transform(new Vector4f(0.0f, 0.0f, -16.0f, 1.0f));
        Vector4f farPt = lod.transform(new Vector4f(0.0f, 0.0f, -48000.0f, 1.0f));
        assertEquals(-1.0f, nearPt.z / nearPt.w, 1e-4f);
        assertEquals(1.0f, farPt.z / farPt.w, 1e-4f);
    }

    @Test
    void analyticalReverseZMapsNearToOneAndFarToZeroWhilePreservingBobbing() {
        Matrix4f vanilla = new Matrix4f().perspective((float) Math.toRadians(75.0), 1.6f, 0.05f, 256.0f);
        Matrix4f bob = new Matrix4f().translate(0.12f, -0.08f, 0.0f).rotateZ(0.03f);
        Matrix4f combined = new Matrix4f(vanilla).mul(bob);

        Matrix4f lodRev = VoxyRenderSystem.computeAnalyticalProjection(combined, 0.05f, 256.0f, 16.0f, 48000.0f, true);
        // Without bobbing check depth mapping directly
        Matrix4f lodPlainRev = VoxyRenderSystem.computeAnalyticalProjection(vanilla, 0.05f, 256.0f, 16.0f, 48000.0f, true);
        Vector4f nearPt = lodPlainRev.transform(new Vector4f(0.0f, 0.0f, -16.0f, 1.0f));
        Vector4f farPt = lodPlainRev.transform(new Vector4f(0.0f, 0.0f, -48000.0f, 1.0f));
        assertEquals(1.0f, nearPt.z / nearPt.w, 1e-4f);
        assertEquals(0.0f, farPt.z / farPt.w, 1e-4f);

        // With bobbing, must equal ReverseZ.setReverseDepthRow(persp) * bob
        Matrix4f expected = me.cortex.voxy.client.core.rendering.ReverseZ.setReverseDepthRow(
                new Matrix4f().perspective((float) Math.toRadians(75.0), 1.6f, 16.0f, 48000.0f), 16.0f, 48000.0f
        ).mul(bob);
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                assertEquals(expected.get(c, r), lodRev.get(c, r), 1e-4f);
            }
        }
    }

    @Test
    void preservesRigidViewBobbingWhileSwappingDepthRange() {
        Matrix4f vanilla = new Matrix4f().perspective((float) Math.toRadians(75.0), 1.6f, 0.05f, 256.0f);
        Matrix4f bob = new Matrix4f().translate(0.12f, -0.08f, 0.0f).rotateZ(0.03f);
        Matrix4f combined = new Matrix4f(vanilla).mul(bob);

        Matrix4f lod = VoxyRenderSystem.computeAnalyticalProjection(combined, 0.05f, 256.0f, 16.0f, 48000.0f);
        Matrix4f expected = new Matrix4f().perspective((float) Math.toRadians(75.0), 1.6f, 16.0f, 48000.0f).mul(bob);

        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                assertEquals(expected.get(c, r), lod.get(c, r), 1e-4f);
            }
        }
    }

    @Test
    void handlesNonRigidObliqueMatrixViaSafeFallback() {
        Matrix4f oblique = new Matrix4f().perspective((float) Math.toRadians(70.0), 1.5f, 0.05f, 256.0f);
        oblique.m03(0.25f); // Break rigid last-row invariant

        Matrix4f lod = VoxyRenderSystem.computeAnalyticalProjection(oblique, 0.05f, 256.0f, 16.0f, 48000.0f);
        assertTrue(Float.isFinite(lod.m22()));
        assertTrue(Float.isFinite(lod.m32()));
        assertEquals((48000.0f + 16.0f) / (16.0f - 48000.0f), lod.m22(), 1e-6f);
    }
}
