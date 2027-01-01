package com.ashfall.space.item;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.planet.SpaceEnvironment;

/** A spare bottle: use it to fill the worn suit, use it empty in good air to fill the bottle again. */
public class OxygenCanisterItem extends Item {
    /** Ten minutes. */
    public static final int CAPACITY = 20 * 60 * 10;
    private static final int COOLDOWN = 20;

    public OxygenCanisterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        int air = stack.getOrDefault(SpaceRegistry.AIR, 0);
        boolean outside = SpaceEnvironment.hasAir(level, BlockPos.containing(player.getEyePosition()));
        boolean fill = air < CAPACITY && outside;
        if (!fill && (air == 0 || !SpaceSuit.isWorn(player) || SpaceSuit.air(player) >= SpaceSuit.CAPACITY)) {
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide()) {
            stack.set(SpaceRegistry.AIR, fill ? CAPACITY : air - SpaceSuit.addAir(player, air));
            level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35F, fill ? 1.5F : 1.9F);
            player.getCooldowns().addCooldown(stack, COOLDOWN);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13F * stack.getOrDefault(SpaceRegistry.AIR, 0) / CAPACITY);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x55B8B5;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(airLine(stack.getOrDefault(SpaceRegistry.AIR, 0), CAPACITY));
    }

    static Component airLine(int air, int capacity) {
        return Component.translatable("tooltip.ashfall_space.air", String.format("%d:%02d", air / 1200, air / 20 % 60), capacity / 1200).withColor(0x93DED1);
    }
}
