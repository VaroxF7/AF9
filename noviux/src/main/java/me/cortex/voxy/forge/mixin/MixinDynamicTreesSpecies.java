package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.seedgen.compat.DynamicTreesData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Which kind a tree of Dynamic Trees becomes at a place is only answered while a server runs; without one the mod says no and writes a warning, for every tree. Once SeedGen has
 * read the mod's data for a world on somebody else's server the answer is known here as well.
 */
@Pseudo
@Mixin(targets = "com.ferreusveritas.dynamictrees.tree.species.Species", remap = false)
public abstract class MixinDynamicTreesSpecies {
    @Inject(method = "shouldOverrideCommon", at = @At("HEAD"), cancellable = true, remap = false)
    private void noviux$answerWithoutServer(BlockGetter level, BlockPos trunkPos, CallbackInfoReturnable<Boolean> answer) {
        if (DynamicTreesData.answers()) answer.setReturnValue(DynamicTreesData.overridesCommon(this, level, trunkPos));
    }
}
