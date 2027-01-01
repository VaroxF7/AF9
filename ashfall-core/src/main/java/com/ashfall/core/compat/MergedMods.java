package com.ashfall.core.compat;

import com.ashfall.core.AshfallCore;

import net.neoforged.fml.loading.LoadingModList;

import java.util.Map;

/**
 * Small mods whose whole function is part of Ashfall Core now, so the pack no longer needs their jars. While such a jar is still in the mods folder it keeps
 * doing the work and Ashfall's own version stays off: both at once would lay the snow twice.
 * Asked while mixins are applied, so nothing here may touch a Minecraft class.
 */
public final class MergedMods {

    /** Snow on the ground below trees: {@link com.ashfall.core.snow.SnowUnderTrees}. */
    public static final String SNOW_UNDER_TREES = "snowundertrees";
    /** Cheaper head turning of mobs: {@link com.ashfall.core.ai.MobTweaks}. */
    public static final String AI_IMPROVEMENTS = "aiimprovements";

    private static final Map<String, String> NAMES = Map.of(SNOW_UNDER_TREES, "Snow Under Trees", AI_IMPROVEMENTS, "AI Improvements");

    private MergedMods() {}

    /** Whether Ashfall Core does this mod's job: true unless its jar is still loaded. */
    public static boolean replaces(String modId) {
        return LoadingModList.get().getModFileById(modId) == null;
    }

    /** Says in the log which jars can go. */
    public static void logLeftovers() {
        NAMES.forEach((id, name) -> {
            if (!replaces(id)) AshfallCore.LOGGER.warn("{} is part of Ashfall Core now, its jar can be removed from the mods folder. Until then Ashfall's version stays off.", name);
        });
    }
}
