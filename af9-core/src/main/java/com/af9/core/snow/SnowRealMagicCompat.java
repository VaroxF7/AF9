package com.af9.core.snow;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import snownee.snow.Hooks;
import snownee.snow.SnowCommonConfig;

/** Only loaded where Snow Real Magic is. */
final class SnowRealMagicCompat {

    private SnowRealMagicCompat() {}

    static boolean placeSnow(WorldGenLevel level, BlockPos pos) {
        return Hooks.convert(level, pos, level.getBlockState(pos), 1, 2, SnowCommonConfig.placeSnowOnBlockNaturally);
    }
}
