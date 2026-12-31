package com.gregtechceu.gtceu.core.mixins.client;

import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.resources.Identifier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerSkin.class)
public interface PlayerSkinAccessor {

    @Accessor("capeTexture")
    @Mutable
    void gtceu$setCapeTexture(Identifier capeTexture);
}
