package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.seedgen.terrain.DynamicTreeDeterminism;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces {@code GenerationContext.random()} (which delegates to the non-deterministic shared
 * {@code ServerLevel.getRandom()}) with a deterministic per-tree {@link RandomSource} seeded from
 * {@code (worldSeed, originPos)}. Ensures {@code JoCodeRegistry.getRandomCode} and gen features
 * select the exact same tree shape in SeedGen LODs and real server chunks (both via DynamicTrees
 * worldgen and {@code NovigenDynamicTrees}).
 *
 * <p>Optional ({@code @Pseudo}, {@code require = 0}): inert when DynamicTrees is not installed.
 */
@Pseudo
@Mixin(targets = "com.ferreusveritas.dynamictrees.worldgen.GenerationContext", remap = false)
public abstract class MixinGenerationContext {
    @Shadow(remap = false)
    @Final
    private BlockPos originPos;

    @Shadow(remap = false)
    public abstract LevelAccessor level();

    @Unique
    private RandomSource noviux$deterministicRandom;

    @Inject(
            method = "random()Lnet/minecraft/util/RandomSource;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void noviux$deterministicTreeRandom(CallbackInfoReturnable<RandomSource> cir) {
        if (this.noviux$deterministicRandom == null) {
            BlockPos pos = this.originPos;
            LevelAccessor lvl = this.level();
            if (pos != null && lvl instanceof WorldGenLevel wgl) {
                this.noviux$deterministicRandom = DynamicTreeDeterminism.createTreeRandom(
                        wgl.getSeed(), pos.getX(), pos.getY(), pos.getZ());
            }
        }
        if (this.noviux$deterministicRandom != null) {
            cir.setReturnValue(this.noviux$deterministicRandom);
        }
    }
}
