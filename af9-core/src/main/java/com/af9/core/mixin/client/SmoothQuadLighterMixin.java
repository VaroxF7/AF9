package com.af9.core.mixin.client;

import com.af9.core.client.light.NeighbourLightCache;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.lighting.SmoothQuadLighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge's smooth lighter (used by Embeddium for every block when the Forge experimental light pipeline is on) reads the same neighbour
 * positions again for every block. Within an Embeddium chunk build these reads come from {@link NeighbourLightCache}: same calls, same
 * arguments, computed once per position. Outside a build (Forge's own lighters) the cache is never active and every call goes through.
 * Each redirect is correct on its own, so a redirect that does not apply on another Forge build only loses that part of the saving.
 */
@Mixin(value = SmoothQuadLighter.class, remap = false)
public abstract class SmoothQuadLighterMixin implements NeighbourLightCache.Holder {
    @Unique
    private NeighbourLightCache af9$cache;
    @Unique
    private long af9$start;

    @Override
    public void af9$beginBuild(BlockAndTintGetter level) {
        if (!NeighbourLightCache.ENABLED) return;
        if (this.af9$cache == null) this.af9$cache = new NeighbourLightCache();
        this.af9$cache.begin(level);
    }

    @Redirect(method = "computeLightingAt", require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/BlockAndTintGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState af9$blockState(BlockAndTintGetter level, BlockPos pos) {
        var c = this.af9$cache;
        return c == null ? level.getBlockState(pos) : c.blockState(level, pos);
    }

    @Redirect(method = "computeLightingAt", require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/block/state/BlockState;getLightBlock(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int af9$lightBlock(BlockState state, BlockGetter getter, BlockPos pos) {
        var c = this.af9$cache;
        return c != null && getter instanceof BlockAndTintGetter level ? c.lightBlock(state, level, pos) : state.getLightBlock(getter, pos);
    }

    @Redirect(method = "computeLightingAt", require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I"))
    private int af9$lightColor(BlockAndTintGetter level, BlockState state, BlockPos pos) {
        var c = this.af9$cache;
        return c == null ? LevelRenderer.getLightColor(level, state, pos) : c.lightColor(level, state, pos);
    }

    @Redirect(method = "computeLightingAt", require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShadeBrightness(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
    private float af9$shade(BlockState state, BlockGetter getter, BlockPos pos) {
        var c = this.af9$cache;
        return c != null && getter instanceof BlockAndTintGetter level ? c.shade(state, level, pos) : state.getShadeBrightness(getter, pos);
    }

    //---- -Daf9.forgeLightProfile=true ----
    @Inject(method = "computeLightingAt", at = @At("HEAD"), require = 0)
    private void af9$profileStart(BlockAndTintGetter level, BlockPos origin, BlockState state, CallbackInfo ci) {
        if (NeighbourLightCache.PROFILE) this.af9$start = System.nanoTime();
    }

    @Inject(method = "computeLightingAt", at = @At("RETURN"), require = 0)
    private void af9$profileEnd(BlockAndTintGetter level, BlockPos origin, BlockState state, CallbackInfo ci) {
        if (NeighbourLightCache.PROFILE) NeighbourLightCache.profile(System.nanoTime() - this.af9$start);
    }
}
