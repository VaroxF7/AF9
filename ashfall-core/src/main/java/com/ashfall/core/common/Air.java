package com.ashfall.core.common;

import com.ashfall.core.AshfallCore;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * Where there is air to breathe: everywhere but in the dimensions whose type is in the tag {@code ashfall:airless}
 * (data/ashfall/tags/dimension_type/airless.json: the Moon, the asteroids, the gas giants).
 */
public final class Air {

    public static final TagKey<DimensionType> AIRLESS = TagKey.create(Registries.DIMENSION_TYPE,
            AshfallCore.id("airless"));

    private Air() {}

    public static boolean breathable(Level level) {
        return !level.dimensionTypeRegistration().is(AIRLESS);
    }
}
