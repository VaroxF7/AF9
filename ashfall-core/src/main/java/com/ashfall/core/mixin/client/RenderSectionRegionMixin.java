package com.ashfall.core.mixin.client;

import com.ashfall.core.client.skin.TurningRings;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The chunk builder sees air where a turning ring is drawn in place of its blocks. */
@Mixin(RenderSectionRegion.class)
public abstract class RenderSectionRegionMixin {

    @ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
    private BlockState ashfall$turningRings(BlockState state, BlockPos pos) {
        return TurningRings.shown(state, pos.getX(), pos.getY(), pos.getZ());
    }
}
