package com.gregtechceu.gtceu.core.mixins;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(OreVeinRule.VeinType.class)
public interface OreVeinTypeAccessor {

    @Accessor("oreBlock")
    BlockState gtceu$getOreBlock();
}
