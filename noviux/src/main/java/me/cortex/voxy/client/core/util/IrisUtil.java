package me.cortex.voxy.client.core.util;

import me.cortex.voxy.client.compat.ChunkRenderMatrices;
import me.cortex.voxy.client.compat.FogParameters;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.client.core.rendering.Viewport;

/** Oculus/Iris integration point. Stub for now: shader pack support is added in a later milestone. */
public class IrisUtil {
    public record CapturedViewportParameters(ChunkRenderMatrices matrices, FogParameters parameters, int width, int height, double x, double y, double z) {
        public Viewport<?> apply(VoxyRenderSystem vrs) {
            return vrs.setupViewport(this.matrices.projection(), this.matrices.modelView(), this.parameters, this.width, this.height, this.x, this.y, this.z);
        }
    }

    public static boolean USED_IRIS_VIEWPORT;
    public static CapturedViewportParameters CAPTURED_VIEWPORT_PARAMETERS;

    /** Oculus (the Forge Iris) present */
    public static final boolean IRIS_INSTALLED = net.minecraftforge.fml.loading.FMLLoader.getLoadingModList().getModFileById("oculus") != null;
    /**
     * Voxy's Iris integration (the VOXY shader define, voxy patch loading, extra samplers/uniforms, and DhUniformBridge)
     * is enabled by default and can be disabled with -Dnoviux.irisShaders=false or config/noviux-iris-shaders.disabled.
     */
    public static final boolean SHADER_SUPPORT = shaderSupportEnabled();

    private static boolean shaderSupportEnabled() {
        if ("false".equalsIgnoreCase(System.getProperty("noviux.irisShaders", "true"))) {
            return false;
        }
        try {
            return !java.nio.file.Files.exists(net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("noviux-iris-shaders.disabled"));
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean SHADOW_LOOKED_UP;
    private static java.lang.invoke.MethodHandle SHADOW_ACTIVE;

    /** True while Oculus renders the shadow map: the chunk layer stage events are also dispatched then (sun camera, shadow framebuffer), the LOD must not run in that pass. */
    /** the pack rendering pipeline Iris/Oculus currently uses (a new object after every pack reload / option change / shader toggle), null if none */
    public static Object currentIrisPipeline() {
        if (!IRIS_INSTALLED) return null;
        try {
            return net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable();
        } catch (Throwable t) {
            return null;
        }
    }

    /** the shader pack's block state to material ID map (block.properties; Neovis adds block tag entries once the client has the tags), null if none */
    public static Object currentBlockStateIds() {
        if (!IRIS_INSTALLED) return null;
        try {
            return net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings.INSTANCE.getBlockStateIds();
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean irisShadowActive() {
        if (!IRIS_INSTALLED) return false;
        if (!SHADOW_LOOKED_UP) {
            SHADOW_LOOKED_UP = true;
            try {
                SHADOW_ACTIVE = java.lang.invoke.MethodHandles.publicLookup().findStaticGetter(Class.forName("net.irisshaders.iris.shadows.ShadowRenderer"), "ACTIVE", boolean.class);
            } catch (Throwable t) {
                SHADOW_ACTIVE = null;
            }
        }
        if (SHADOW_ACTIVE == null) return false;
        try {
            return (boolean) SHADOW_ACTIVE.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }
    public static void clearIrisSamplers() {}
    public static void reload() {}
    private static java.lang.reflect.Method IS_IN_USE;
    private static Object IRIS_API;
    private static boolean lookedUp;

    /** True when an Oculus/Iris shader pack is active. Voxy is not drawn then (no shader pack pipeline yet): drawing LODs into the main target under a pack washes out the whole image. */
    public static boolean irisShaderPackEnabled() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                var cls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                IRIS_API = cls.getMethod("getInstance").invoke(null);
                IS_IN_USE = cls.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                IS_IN_USE = null;
            }
        }
        if (IS_IN_USE == null) return false;
        try {
            return (Boolean) IS_IN_USE.invoke(IRIS_API);
        } catch (Throwable t) {
            return false;
        }
    }
    private static java.lang.reflect.Method GET_PIPELINE_MANAGER, GET_PIPELINE, GET_DEPTH;
    private static java.lang.reflect.Field RENDER_TARGETS;
    private static boolean depthLookedUp;

    /** GL texture id of the shader pack's world depth buffer (Oculus RenderTargets.getDepthTexture), 0 if unavailable. Voxy needs it to know where the pack drew terrain. */
    public static int packDepthTexture() {
        try {
            if (!depthLookedUp) {
                depthLookedUp = true;
                var iris = Class.forName("net.irisshaders.iris.Iris");
                GET_PIPELINE_MANAGER = iris.getMethod("getPipelineManager");
                var pm = Class.forName("net.irisshaders.iris.pipeline.PipelineManager");
                GET_PIPELINE = pm.getMethod("getPipelineNullable");
                var irp = Class.forName("net.irisshaders.iris.pipeline.IrisRenderingPipeline");
                RENDER_TARGETS = irp.getDeclaredField("renderTargets");
                RENDER_TARGETS.setAccessible(true);
                GET_DEPTH = Class.forName("net.irisshaders.iris.targets.RenderTargets").getMethod("getDepthTexture");
            }
            if (GET_PIPELINE_MANAGER == null || RENDER_TARGETS == null || GET_DEPTH == null) return 0;
            Object pipeline = GET_PIPELINE.invoke(GET_PIPELINE_MANAGER.invoke(null));
            if (pipeline == null || !RENDER_TARGETS.getDeclaringClass().isInstance(pipeline)) return 0;
            Object rt = RENDER_TARGETS.get(pipeline);
            return rt == null ? 0 : (Integer) GET_DEPTH.invoke(rt);
        } catch (Throwable t) {
            GET_DEPTH = null;
            return 0;
        }
    }

    public static boolean irisShadersEnabledInConfig() { return false; }
    public static void disableIrisShaders() {}
}
