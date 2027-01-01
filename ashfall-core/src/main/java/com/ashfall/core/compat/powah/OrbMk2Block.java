package com.ashfall.core.compat.powah;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

import owmii.powah.block.energizing.EnergizingOrbBlock;

/**
 * The Energizing Orb Mk2's block. It is a Powah orb block (a subclass), so Powah's energizing rods find it, link to it and
 * charge it, the wrench works on it and it places like the orb does. A click opens its screen instead of putting one item in.
 */
public class OrbMk2Block extends EnergizingOrbBlock {

    public OrbMk2Block(Properties properties) {
        super(properties.mapColor(MapColor.METAL).strength(2.0F, 20.0F).sound(BlockSoundSets.METAL).noOcclusion());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new OrbMk2BlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof OrbMk2BlockEntity orb && player instanceof ServerPlayer serverPlayer) {
            serverPlayer.openMenu(orb);
        }
        return InteractionResult.SUCCESS;
    }
}
