package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.seedgen.terrain.DynamicTreeDeterminism;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates the unsynchronized static {@code DynamicTreeFeature.RANDOM} data race and
 * generation-order dependence across SeedGen's parallel {@code RealChunkPipeline} workers,
 * C2ME workers, and real server chunk generation.
 *
 * <p>Optional ({@code @Pseudo}, {@code require = 0}): inert when DynamicTrees is not installed.
 */
@Pseudo
@Mixin(targets = "com.ferreusveritas.dynamictrees.worldgen.DynamicTreeFeature", remap = false)
public class MixinDynamicTreeFeature {
    @Unique
    private static final ThreadLocal<RandomSource> NOVIUX_TL_RANDOM = new ThreadLocal<>();

    @Inject(
            method = "generateTree(Lcom/ferreusveritas/dynamictrees/util/LevelContext;Lcom/ferreusveritas/dynamictrees/worldgen/BiomeDatabase$EntryReader;Lcom/ferreusveritas/dynamictrees/systems/poissondisc/PoissonDisc;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lcom/ferreusveritas/dynamictrees/util/SafeChunkBounds;)Lcom/ferreusveritas/dynamictrees/worldgen/DynamicTreeFeature$GeneratorResult;",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void noviux$initDeterministicRandom(
            @Coerce Object levelContext,
            @Coerce Object entry,
            @Coerce Object disc,
            BlockPos chunkOrigin,
            BlockPos groundPos,
            @Coerce Object bounds,
            CallbackInfoReturnable<Object> cir) {
        if (groundPos != null) {
            long worldSeed = DynamicTreeDeterminism.extractLevelContextSeed(levelContext);
            NOVIUX_TL_RANDOM.set(DynamicTreeDeterminism.createTreeRandom(
                    worldSeed, groundPos.getX(), groundPos.getY(), groundPos.getZ()));
        }
    }

    @ModifyArg(
            method = "generateTree(Lcom/ferreusveritas/dynamictrees/util/LevelContext;Lcom/ferreusveritas/dynamictrees/worldgen/BiomeDatabase$EntryReader;Lcom/ferreusveritas/dynamictrees/systems/poissondisc/PoissonDisc;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lcom/ferreusveritas/dynamictrees/util/SafeChunkBounds;)Lcom/ferreusveritas/dynamictrees/worldgen/DynamicTreeFeature$GeneratorResult;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/ferreusveritas/dynamictrees/api/worldgen/BiomePropertySelectors$SpeciesSelector;getSpecies(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/util/RandomSource;)Lcom/ferreusveritas/dynamictrees/api/worldgen/BiomePropertySelectors$SpeciesSelection;",
                    remap = false
            ),
            index = 2,
            remap = false,
            require = 0
    )
    private RandomSource noviux$deterministicSpeciesRandom(RandomSource original) {
        RandomSource r = NOVIUX_TL_RANDOM.get();
        return r != null ? r : original;
    }

    @ModifyArg(
            method = "generateTree(Lcom/ferreusveritas/dynamictrees/util/LevelContext;Lcom/ferreusveritas/dynamictrees/worldgen/BiomeDatabase$EntryReader;Lcom/ferreusveritas/dynamictrees/systems/poissondisc/PoissonDisc;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lcom/ferreusveritas/dynamictrees/util/SafeChunkBounds;)Lcom/ferreusveritas/dynamictrees/worldgen/DynamicTreeFeature$GeneratorResult;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/ferreusveritas/dynamictrees/api/worldgen/BiomePropertySelectors$ChanceSelector;getChance(Lnet/minecraft/util/RandomSource;Lcom/ferreusveritas/dynamictrees/tree/species/Species;I)Lcom/ferreusveritas/dynamictrees/api/worldgen/BiomePropertySelectors$Chance;",
                    remap = false
            ),
            index = 0,
            remap = false,
            require = 0
    )
    private RandomSource noviux$deterministicChanceRandom(RandomSource original) {
        RandomSource r = NOVIUX_TL_RANDOM.get();
        return r != null ? r : original;
    }

    @ModifyArg(
            method = "generateTree(Lcom/ferreusveritas/dynamictrees/util/LevelContext;Lcom/ferreusveritas/dynamictrees/worldgen/BiomeDatabase$EntryReader;Lcom/ferreusveritas/dynamictrees/systems/poissondisc/PoissonDisc;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lcom/ferreusveritas/dynamictrees/util/SafeChunkBounds;)Lcom/ferreusveritas/dynamictrees/worldgen/DynamicTreeFeature$GeneratorResult;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/ferreusveritas/dynamictrees/util/CoordUtils;getRandomDir(Lnet/minecraft/util/RandomSource;)Lnet/minecraft/core/Direction;",
                    remap = false
            ),
            index = 0,
            remap = false,
            require = 0
    )
    private RandomSource noviux$deterministicDirRandom(RandomSource original) {
        RandomSource r = NOVIUX_TL_RANDOM.get();
        return r != null ? r : original;
    }

    @Inject(
            method = "generateTree(Lcom/ferreusveritas/dynamictrees/util/LevelContext;Lcom/ferreusveritas/dynamictrees/worldgen/BiomeDatabase$EntryReader;Lcom/ferreusveritas/dynamictrees/systems/poissondisc/PoissonDisc;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lcom/ferreusveritas/dynamictrees/util/SafeChunkBounds;)Lcom/ferreusveritas/dynamictrees/worldgen/DynamicTreeFeature$GeneratorResult;",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void noviux$clearDeterministicRandom(CallbackInfoReturnable<Object> cir) {
        NOVIUX_TL_RANDOM.remove();
    }
}
