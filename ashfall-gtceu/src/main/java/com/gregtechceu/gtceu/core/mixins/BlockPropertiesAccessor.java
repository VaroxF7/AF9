package com.gregtechceu.gtceu.core.mixins;

import java.util.function.Predicate;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Function;
import java.util.function.ToIntFunction;

@Mixin(BlockBehaviour.Properties.class)
public interface BlockPropertiesAccessor {

    @Accessor
    float getDestroyTime();

    @Accessor
    float getExplosionResistance();

    @Accessor
    boolean isHasCollision();

    @Accessor
    boolean isIsRandomlyTicking();

    @Accessor
    ToIntFunction<BlockState> getLightEmission();

    @Accessor
    Function<BlockState, MapColor> getMapColor();

    @Accessor
    Optional<ResourceKey<BlockSoundSet>> getBlockSoundSet();

    @Accessor
    void setBlockSoundSet(Optional<ResourceKey<BlockSoundSet>> sounds);

    @Accessor
    float getFriction();

    @Accessor
    float getSpeedFactor();

    @Accessor
    boolean isDynamicShape();

    @Accessor
    boolean isCanOcclude();

    @Accessor
    boolean isIsAir();

    @Accessor
    boolean isIgnitedByLava();

    @Accessor
    boolean isLiquid();

    @Accessor
    boolean isForceSolidOff();

    @Accessor
    boolean isForceSolidOn();

    @Accessor
    PushReaction getPushReaction();

    @Accessor
    boolean isRequiresCorrectToolForDrops();

    @Nullable
    @Accessor
    BlockBehaviour.OffsetFunction getOffsetFunction();

    @Accessor
    void setOffsetFunction(@Nullable BlockBehaviour.OffsetFunction function);

    @Accessor
    boolean isSpawnTerrainParticles();

    @Accessor
    FeatureFlagSet getRequiredFeatures();

    @Accessor
    void setRequiredFeatures(FeatureFlagSet set);

    @Accessor
    Predicate<BlockState> getEmissiveRendering();

    @Accessor
    NoteBlockInstrument getInstrument();

    @Accessor
    boolean isReplaceable();
}
