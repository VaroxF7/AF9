package com.ashfall.space.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;

import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.block.LaunchPadBlock;
import com.ashfall.space.entity.RocketEntity;

/** Stands a rocket on a launch pad. */
public class RocketItem extends Item {
    public RocketItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        BlockState state = context.getLevel().getBlockState(context.getClickedPos());
        Player player = context.getPlayer();
        if (!state.is(SpaceRegistry.LAUNCH_PAD)) {
            if (player != null && player.level().isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.ashfall_space.needs_pad"));
            }
            return InteractionResult.FAIL;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos middle = LaunchPadBlock.middle(context.getClickedPos(), state);
        RocketEntity rocket = SpaceRegistry.ROCKET.get().create(level, EntitySpawnReason.SPAWN_ITEM_USE);
        if (rocket == null) {
            return InteractionResult.FAIL;
        }
        float facing = player == null ? 0F : Math.round(player.getYRot() / 90F) * 90F + 180F;
        rocket.snapTo(middle.getX() + 0.5, middle.getY() + LaunchPadBlock.HEIGHT / 16.0, middle.getZ() + 0.5, facing, 0F);
        if (!level.noCollision(rocket, rocket.getBoundingBox().deflate(0.01))) {
            if (player != null) {
                player.sendOverlayMessage(Component.translatable("message.ashfall_space.no_room"));
            }
            return InteractionResult.FAIL;
        }
        level.addFreshEntity(rocket);
        context.getItemInHand().consume(1, player);
        return InteractionResult.SUCCESS;
    }
}
