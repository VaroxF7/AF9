package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.forge.LeafCulling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Leaf culling for blocks the game's own renderer draws (moving contraptions, previews), see {@link LeafCulling}. */
@Mixin(value = Block.class, remap = false)
public class MixinBlock {
    @Inject(method = {"shouldRenderFace", "m_152444_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private static void voxy$cullDeepLeaves(BlockState self, BlockGetter view, BlockPos pos, Direction facing, BlockPos facingPos,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (LeafCulling.hiddenBehindLeaves(self, view, pos, facing)) {
            cir.setReturnValue(false);
        }
    }
}
