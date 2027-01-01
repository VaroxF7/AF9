package com.gregtechceu.gtceu.common.item.behavior;

import com.gregtechceu.gtceu.api.item.component.IInteractionItem;
import com.gregtechceu.gtceu.common.entity.DynamiteEntity;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;


public class DynamiteBehaviour implements IInteractionItem {

    @Override
    public InteractionResult use(ItemStack item, Level level, Player player,
                                                  InteractionHand usedHand) {
        if (!player.isCreative()) {
            item.shrink(1);
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        DynamiteEntity entity = new DynamiteEntity(player, level);
        entity.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 0.7F, 1.0F);

        level.addFreshEntity(entity);

        return InteractionResult.SUCCESS;
    }
}
