package com.ashfall.upscale.pipeline;

import net.neoforged.fml.ModList;
import org.joml.Vector4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.Supplier;

/** Everything that has to do with Iris, which is optional: is a shader pack on, and can FSR do its anti-aliasing. */
public final class ShaderPackCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger("Ashfall Upscale");
    private static final Object IRIS_API = findApi();
    private static Method shaderPackInUse;

    private static ShaderPackPatches loading = new ShaderPackPatches();
    private static ShaderPackPatches.Style loadedStyle;
    /** The pack {@link #replaceable} was worked out for. */
    private static Object checkedPack;
    private static boolean replaceable;
    private static boolean uniformRegistered;

    /** Value of {@link ShaderPackPatches#UNIFORM} for the current frame. */
    private static final Vector4f JITTER_UNIFORM = new Vector4f();

    private ShaderPackCompat() {
    }

    private static Object findApi() {
        if (!ModList.get().isLoaded("iris")) {
            return null;
        }
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            shaderPackInUse = api.getMethod("isShaderPackInUse");
            return api.getMethod("getInstance").invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("Iris is installed but its API was not found", e);
            return null;
        }
    }

    static boolean isShaderPackInUse() {
        if (IRIS_API == null) {
            return false;
        }
        try {
            return (boolean) shaderPackInUse.invoke(IRIS_API);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Iris reads a source file of a shader pack. */
    public static String patchSource(String source) {
        return loading.patch(source);
    }

    /** Iris has read all files of a shader pack. */
    public static void onSourcesRead() {
        loadedStyle = loading.style();
        loading = new ShaderPackPatches();
        checkedPack = null;
    }

    /** Adds our uniform to the ones Iris offers to shader packs. */
    public static void registerUniform(Object uniformHolder) {
        try {
            ClassLoader loader = uniformHolder.getClass().getClassLoader();
            Class<?> holder = Class.forName("net.irisshaders.iris.gl.uniform.UniformHolder", false, loader);
            Class<?> frequency = Class.forName("net.irisshaders.iris.gl.uniform.UniformUpdateFrequency", false, loader);
            Object perFrame = frequency.getField("PER_FRAME").get(null);
            Supplier<Vector4f> value = () -> JITTER_UNIFORM;
            holder.getMethod("uniform4f", frequency, String.class, Supplier.class)
                    .invoke(uniformHolder, perFrame, ShaderPackPatches.UNIFORM, value);
            uniformRegistered = true;
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("This Iris version does not take our uniform; shader packs keep their own anti-aliasing", e);
        }
    }

    /** Whether the running shader pack can hand its camera offset and anti-aliasing over to the upscaler. */
    static boolean canReplaceAntiAliasing() {
        if (!uniformRegistered || loadedStyle == null) {
            return false;
        }
        try {
            Object pack = ((Optional<?>) Class.forName("net.irisshaders.iris.Iris")
                    .getMethod("getCurrentPack").invoke(null)).orElse(null);
            if (pack != checkedPack) {
                checkedPack = pack;
                replaceable = pack != null && usesTemporalAntiAliasing(pack);
                LOGGER.info(replaceable
                        ? "The upscaler takes over the anti-aliasing of this shader pack"
                        : "The anti-aliasing of this shader pack is off; upscaling without camera jitter");
            }
            return replaceable;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.warn("Could not read the settings of the shader pack; it keeps its own anti-aliasing", e);
            loadedStyle = null;
            return false;
        }
    }

    /** With its anti-aliasing switched off, a pack does not move the camera, so there is nothing to take over. */
    private static boolean usesTemporalAntiAliasing(Object pack) throws ReflectiveOperationException {
        Object options = pack.getClass().getMethod("getShaderPackOptions").invoke(pack);
        Object values = options.getClass().getMethod("getOptionValues").invoke(options);
        Class<?> type = Class.forName("net.irisshaders.iris.shaderpack.option.values.OptionValues");
        if (loadedStyle == ShaderPackPatches.Style.CHOCAPIC) {
            Method flag = type.getMethod("getBooleanValueOrDefault", String.class);
            return (boolean) flag.invoke(values, "TAA") && !(boolean) flag.invoke(values, "TAA_UPSCALING");
        }
        Method text = type.getMethod("getStringValueOrDefault", String.class);
        int taa = Integer.parseInt((String) text.invoke(values, "TAA_DEFINE"));
        // -1 leaves it to the quality profile, which has it from "Medium" on
        return taa == 1 || taa == -1 && Integer.parseInt((String) text.invoke(values, "DETAIL_QUALITY")) >= 2;
    }

    /** Sets the camera offset, in render pixels, for the pack's shaders; {@code active} false gives the pack its own back. */
    static void setJitter(boolean active, float x, float y) {
        if (active) {
            JITTER_UNIFORM.set(2.0f * x, 2.0f * y, 1.0f, 0.0f);
        } else {
            JITTER_UNIFORM.zero();
        }
    }
}
