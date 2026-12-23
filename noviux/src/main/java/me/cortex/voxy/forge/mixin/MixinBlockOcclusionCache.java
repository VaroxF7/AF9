package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.forge.LeafCulling;
import me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockOcclusionCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Leaf culling in Embeddium's chunk meshes, see {@link LeafCulling}. */
@Mixin(value = BlockOcclusionCache.class, remap = false)
public class MixinBlockOcclusionCache {
    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true, remap = false)
    private void voxy$cullDeepLeaves(BlockState self, BlockGetter view, BlockPos pos, Direction facing, CallbackInfoReturnable<Boolean> cir) {
        if (LeafCulling.hiddenInChunk(self, view, pos, facing)) {
            cir.setReturnValue(false);
        }
    }
}
