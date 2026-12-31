package com.gregtechceu.gtceu.core.mixins.client;

import net.minecraft.client.player.ClientInput;
import com.gregtechceu.gtceu.api.item.armor.ArmorUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Input;
import net.minecraft.client.player.LocalPlayer;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    @Shadow
    public ClientInput input;

    @Shadow
    @Final
    protected Minecraft minecraft;

    // Note: We strictly check for if the sprint key is down, double-tapping any strafe key would possibly start
    // Sprinting and would feel very awful for most players
    @ModifyExpressionValue(method = "canStartSprinting",
                           at = @At(value = "INVOKE",
                                    target = "Lnet/minecraft/client/player/ClientInput;hasForwardImpulse()Z"))
    private boolean gtceu$startOmnidirectionalSprint(boolean original) {
        return original || minecraft.options.keySprint.isDown() &&
                input.getMoveVector().length() >= 0.8F &&
                ArmorUtils.canSprintInAnyDirection((LocalPlayer) (Object) this);
    }

    @ModifyExpressionValue(method = { "shouldStopRunSprinting", "shouldStopSwimSprinting" },
                           at = @At(value = "INVOKE",
                                    target = "Lnet/minecraft/client/player/ClientInput;hasForwardImpulse()Z"))
    private boolean gtceu$keepOmnidirectionalSprint(boolean original) {
        return original || input.getMoveVector().lengthSquared() > 0.0F &&
                ArmorUtils.canSprintInAnyDirection((LocalPlayer) (Object) this);
    }
}
