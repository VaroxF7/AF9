package me.cortex.voxy.client.iris;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.client.core.compat.DhUniformBridge;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

import java.util.function.Supplier;

import static net.irisshaders.iris.gl.uniform.UniformUpdateFrequency.PER_FRAME;

public class VoxyUniforms {
    //TODO: fix this so that it directly capturesthe render system? (or atleast the holder?)

    public static Matrix4f getViewProjection() {
        var vrs = IVoxyRenderSystemHolder.getNullable();
        if (vrs == null) {
            return new Matrix4f();
        }
        var view = vrs.getViewport();
        if (view == null) return new Matrix4f();
        return new Matrix4f(view.MVP);
    }

    public static Matrix4f getModelView() {
        var vrs = IVoxyRenderSystemHolder.getNullable();
        if (vrs == null) {
            return new Matrix4f();
        }
        var viewport = vrs.getViewport();
        if (viewport == null) return new Matrix4f();
        return new Matrix4f(viewport.modelView);
    }

    public static Matrix4f getProjection() {
        var vrs = IVoxyRenderSystemHolder.getNullable();
        if (vrs == null) {
            return new Matrix4f();
        }
        var view = vrs.getViewport();
        if (view == null) return new Matrix4f();
        var mat = view.projection;
        if (mat == null) {
            return new Matrix4f();
        }
        return new Matrix4f(mat);
    }

    //In is safe to mutate

    public static void addUniforms(UniformHolder uniforms) {
        uniforms
                .uniform1i(PER_FRAME, "vxRenderDistance", ()->Math.round(VoxyConfig.CONFIG.sectionRenderDistance*32))//In chunks
                .uniformMatrix(PER_FRAME, "vxViewProj", VoxyUniforms::getViewProjection)
                .uniformMatrix(PER_FRAME, "vxViewProjInv", new Inverted(VoxyUniforms::getViewProjection))
                .uniformMatrix(PER_FRAME, "vxViewProjPrev", new PreviousMat(VoxyUniforms::getViewProjection))
                .uniformMatrix(PER_FRAME, "vxModelView", VoxyUniforms::getModelView)
                .uniformMatrix(PER_FRAME, "vxModelViewInv", new Inverted(VoxyUniforms::getModelView))
                .uniformMatrix(PER_FRAME, "vxModelViewPrev", new PreviousMat(VoxyUniforms::getModelView))
                .uniformMatrix(PER_FRAME, "vxProj", VoxyUniforms::getProjection)
                .uniformMatrix(PER_FRAME, "vxProjInv", new Inverted(VoxyUniforms::getProjection))
                .uniformMatrix(PER_FRAME, "vxProjPrev", new PreviousMat(VoxyUniforms::getProjection));

        if (DhUniformBridge.isActive()) {
            uniforms
                    .uniform1f(PER_FRAME, "dhNearPlane", VoxyRenderSystem::getVanillaRenderDistance)
                    .uniform1f(PER_FRAME, "dhFarPlane", VoxyRenderSystem::currentLodFarPlane)
                    .uniform1i(PER_FRAME, "dhRenderDistance", () -> Math.round(VoxyConfig.CONFIG.sectionRenderDistance * 32 * 16))
                    .uniformMatrix(PER_FRAME, "dhProjection", VoxyUniforms::getProjection)
                    .uniformMatrix(PER_FRAME, "dhProjectionInverse", new Inverted(VoxyUniforms::getProjection))
                    .uniformMatrix(PER_FRAME, "dhPreviousProjection", new PreviousMat(VoxyUniforms::getProjection));
        }
    }




    private record Inverted(Supplier<Matrix4f> parent) implements Supplier<Matrix4f> {
        private Inverted(Supplier<Matrix4f> parent) {
            this.parent = parent;
        }

        public Matrix4f get() {
            Matrix4f copy = new Matrix4f(this.parent.get());
            copy.invert();
            return copy;
        }

        public Supplier<Matrix4f> parent() {
            return this.parent;
        }
    }

    /**
     * Matrix of the previous FRAME. Iris evaluates a uniform supplier once per program that uses it, so "the value of the last call" is often the value of the
     * same frame (no motion for Photon's temporal reprojection: the LOD smears when the camera moves). The history only advances when the LOD frame id changes.
     */
    private static class PreviousMat implements Supplier<Matrix4f> {
        private final Supplier<Matrix4f> parent;
        private Matrix4f previous = new Matrix4f();
        private Matrix4f current = null;
        private int lastFrame = Integer.MIN_VALUE;

        PreviousMat(Supplier<Matrix4f> parent) {
            this.parent = parent;
        }

        private static int frame() {
            var vrs = IVoxyRenderSystemHolder.getNullable();
            if (vrs == null) return Integer.MIN_VALUE + 1;
            var view = vrs.getViewport();
            return view == null ? Integer.MIN_VALUE + 1 : view.frameId;
        }

        public Matrix4f get() {
            int frame = frame();
            if (this.current == null) {
                this.current = new Matrix4f(this.parent.get());
                this.previous = new Matrix4f(this.current);
                this.lastFrame = frame;
            } else if (frame != this.lastFrame) {
                this.previous = this.current;
                this.current = new Matrix4f(this.parent.get());
                this.lastFrame = frame;
            }
            return new Matrix4f(this.previous);
        }
    }
}
