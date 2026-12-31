package com.ashfall.lod.render;

import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/** Asks Iris, if it is installed, whether a shader pack is in charge of the picture. */
final class ShaderPacks {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/iris");

    private static Object api;
    private static Method inUse;

    static {
        if (ModList.get().isLoaded("iris")) {
            try {
                Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                api = type.getMethod("getInstance").invoke(null);
                inUse = type.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("This version of Iris does not say whether a shader pack is active", e);
            }
        }
    }

    private ShaderPacks() {}

    static boolean isActive() {
        if (inUse == null) {
            return false;
        }
        try {
            return (boolean) inUse.invoke(api);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
