package com.gregtechceu.gtceu.common.data;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.sounds.BlockSoundSet;

@SuppressWarnings("deprecation")
public class GTSoundTypes {

    public static final BlockSoundSet METAL_PIPE = new BlockSoundSet(1.0f, 1.0f,
            GTSoundEntries.METAL_PIPE.value().getMainEvent(),
            SoundEvents.STONE_STEP, SoundEvents.STONE_PLACE, SoundEvents.STONE_HIT, SoundEvents.STONE_FALL);
}
