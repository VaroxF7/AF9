package com.gregtechceu.gtceu.common.data;

import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.sounds.BlockSoundSet;

import org.jetbrains.annotations.Nullable;

public class GTSoundTypes {

    /** Defined in {@code data/gtceu/block_sound_set/metal_pipe.json} */
    public static final ResourceKey<BlockSoundSet> METAL_PIPE = ResourceKey.create(Registries.BLOCK_SOUND_SET,
            GTCEu.id("metal_pipe"));

    /**
     * Plays the same sound a player hears when placing a block with the given sounds.
     */
    public static void playPlaceSound(Level level, @Nullable Player player, BlockPos pos,
                                      ResourceKey<BlockSoundSet> sounds) {
        level.registryAccess().get(sounds).ifPresent(holder -> playPlaceSound(level, player, pos, holder.value()));
    }

    public static void playPlaceSound(Level level, @Nullable Player player, BlockPos pos, BlockSoundSet sounds) {
        sounds.placeSound().ifPresent(sound -> level.playSound(player, pos, sound, SoundSource.BLOCKS,
                (sounds.volume() + 1.0F) / 2.0F, sounds.pitch() * 0.8F));
    }
}
