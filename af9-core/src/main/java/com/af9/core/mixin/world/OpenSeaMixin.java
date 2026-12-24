package com.af9.core.mixin.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the water between the floes of Novigen's polar seas open. The game freezes water beside any block in a snowy biome, one block at a time, so the leads
 * and bays round a player would grow shut within a few days. Snow still falls and lies there. Asked last, only when the game is about to freeze a block.
 */
@Mixin(Biome.class)
public abstract class OpenSeaMixin {

    @Unique
    private static final TagKey<Biome> AF9$OPEN_SEA = TagKey.create(Registries.BIOME, new ResourceLocation("novigen", "open_sea"));

    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", at = @At("RETURN"), cancellable = true)
    private void af9$openSea(LevelReader level, BlockPos pos, boolean edgesOnly, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && level.getBiome(pos).is(AF9$OPEN_SEA)) cir.setReturnValue(false);
    }
}
