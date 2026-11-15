package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.client.config.VoxyConfig;
import me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockOcclusionCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Noviux leaf culling (vanilla chunk meshes only): a leaf face whose neighbour in that direction is a leaf block and that
 * has another leaf or an opaque block right behind it lies at least two blocks inside the canopy and cannot be seen
 * through the transparent texels of the outer two layers, so it is not meshed.
 */
@Mixin(value = BlockOcclusionCache.class, remap = false)
public class MixinBlockOcclusionCache {
    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true, remap = false)
    private void voxy$cullDeepLeaves(BlockState self, BlockGetter view, BlockPos pos, Direction facing, CallbackInfoReturnable<Boolean> cir) {
        if (!(self.getBlock() instanceof LeavesBlock) || !VoxyConfig.CONFIG.cullLeaves) return;
        var near = view.getBlockState(pos.relative(facing));
        if (!(near.getBlock() instanceof LeavesBlock)) return;
        var far = view.getBlockState(pos.relative(facing, 2));
        if (far.getBlock() instanceof LeavesBlock || far.canOcclude()) {
            cir.setReturnValue(false);
        }
    }
}
