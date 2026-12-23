package com.af9.core.compat;

import com.af9.core.AF9Core;

import net.minecraftforge.fml.loading.LoadingModList;

import java.util.Map;

/**
 * Small mods whose whole function is part of AF9 Core now, so the pack no longer needs their jars. While such a jar is still in the mods folder it keeps
 * doing the work and AF9's own version stays off: both at once would blur the screen twice and lay the snow twice.
 * Asked while mixins are applied, so nothing here may touch a Minecraft class.
 */
public final class MergedMods {

    /** The background blur of open screens: {@link com.af9.core.client.blur.MenuBlur}. */
    public static final String BLUR = "blur";
    /** Snow on the ground below trees: {@link com.af9.core.snow.SnowUnderTrees}. */
    public static final String SNOW_UNDER_TREES = "snowundertrees";
    /** Shift-crafting in Tinkers' Crafting Station: the mixins in {@code com.af9.core.mixin.tconstruct} and {@code .kubejs}. */
    public static final String CRAFTING_STATION_FIX = "craftingstationfix";
    /** Cheaper head turning of mobs: {@link com.af9.core.ai.MobTweaks}. */
    public static final String AI_IMPROVEMENTS = "aiimprovements";

    private static final Map<String, String> NAMES = Map.of(BLUR, "Blur", SNOW_UNDER_TREES, "Snow Under Trees",
            CRAFTING_STATION_FIX, "Crafting Station Fix", AI_IMPROVEMENTS, "AI Improvements");

    private MergedMods() {}

    /** Whether AF9 Core does this mod's job: true unless its jar is still loaded. */
    public static boolean replaces(String modId) {
        return LoadingModList.get().getModFileById(modId) == null;
    }

    /** Says in the log which jars can go. */
    public static void logLeftovers() {
        NAMES.forEach((id, name) -> {
            if (!replaces(id)) AF9Core.LOGGER.warn("{} is part of AF9 Core now, its jar can be removed from the mods folder. Until then AF9's version stays off.", name);
        });
    }
}
