package com.gregtechceu.gtceu.core.mixins;

import java.util.Optional;
import org.spongepowered.asm.mixin.Mutable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.storage.loot.LootTable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockBehaviour.class)
public interface BlockBehaviourAccessor {

    @Mutable
    @Accessor
    void setDrops(Optional<ResourceKey<LootTable>> location);
}
