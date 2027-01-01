package com.ashfall.lod.render;

import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Asks Sodium up to where it draws. It keeps sections in memory that it does not draw because they are too far away.
 *
 * <p>Through reflection, so the mod does not need Sodium.
 */
final class SodiumRange {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/sodium");
    private static final boolean LOADED = ModList.get().isLoaded("sodium");
    private static @Nullable Method options;
    private static Field performance;
    private static Field spherical;

    static {
        if (LOADED) {
            try {
                Method method = Class.forName("net.caffeinemc.mods.sodium.client.SodiumClientMod").getMethod("options");
                performance = method.getReturnType().getField("performance");
                spherical = performance.getType().getField("useSphericalRenderFog");
                options = method;
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("This version of Sodium does not tell how far it draws", e);
            }
        }
    }

    private SodiumRange() {}

    /** Asked every frame, because the setting can change while playing. */
    static VanillaMask.Range current() {
        if (!LOADED) {
            return VanillaMask.Range.CHUNKS;
        }
        if (options != null) {
            try {
                return spherical.getBoolean(performance.get(options.invoke(null))) ? VanillaMask.Range.SPHERE : VanillaMask.Range.CYLINDER;
            } catch (ReflectiveOperationException e) {
                options = null;
                LOGGER.warn("Sodium does not tell how far it draws", e);
            }
        }
        // Too much LOD cannot be seen, too little is a hole.
        return VanillaMask.Range.SPHERE;
    }
}
