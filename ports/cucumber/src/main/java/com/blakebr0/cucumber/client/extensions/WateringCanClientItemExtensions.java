package com.blakebr0.cucumber.client.extensions;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

public class WateringCanClientItemExtensions implements IClientItemExtensions {
    public static final IClientItemExtensions INSTANCE = new WateringCanClientItemExtensions();

    @Override
    public boolean applyCustomHandTransform(PoseStack matrix, PlayerRenderState player, HumanoidArm arm, ItemStack stack, float partialTick, float equipProcess, float swingProcess) {
        int remaining = player.firstPersonHandsAndItems.useItemRemainingTicks;
        if (remaining > 0) {
            float f = (float) (remaining % 20);
            float f1 = f - partialTick + 1.0F;
            float f2 = 1.0F - f1 / 20.0F;
            float f7 = -10.0F + 10.0F * Mth.cos(f2 * 2.0F * (float) Math.PI);

            matrix.rotateDegrees(Axis.XP, f7);
        }

        return false;
    }
}
