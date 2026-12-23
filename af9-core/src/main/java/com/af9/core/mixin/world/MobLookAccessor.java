package com.af9.core.mixin.world;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets {@link com.af9.core.ai.MobTweaks} give a mob another look control. */
@Mixin(Mob.class)
public interface MobLookAccessor {

    @Accessor("lookControl")
    void af9$setLookControl(LookControl control);
}
