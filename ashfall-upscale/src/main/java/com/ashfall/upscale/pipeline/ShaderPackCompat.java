package com.ashfall.upscale.pipeline;

import net.neoforged.fml.ModList;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Asks Iris, if installed, whether a shader pack is drawing the world. */
final class ShaderPackCompat {

    private static final MethodHandle IN_USE = find();

    private ShaderPackCompat() {
    }

    private static MethodHandle find() {
        if (!ModList.get().isLoaded("iris")) {
            return null;
        }
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Object instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            return lookup.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable t) {
            LoggerFactory.getLogger("Ashfall Upscale").warn("Iris is installed but its API was not found", t);
            return null;
        }
    }

    static boolean isShaderPackInUse() {
        if (IN_USE == null) {
            return false;
        }
        try {
            return (boolean) IN_USE.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }
}
