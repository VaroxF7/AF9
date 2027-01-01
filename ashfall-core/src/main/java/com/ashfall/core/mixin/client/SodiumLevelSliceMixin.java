package com.ashfall.core.mixin.client;

import com.ashfall.core.client.skin.TurningRings;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** As {@link RenderSectionRegionMixin}, for Sodium's own chunk builder (without Sodium this does nothing). */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
public abstract class SodiumLevelSliceMixin {

    @ModifyReturnValue(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"),
                       require = 0)
    private BlockState ashfall$turningRings(BlockState state, int x, int y, int z) {
        return TurningRings.shown(state, x, y, z);
    }
}
