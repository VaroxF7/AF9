package com.dtteam.dtbop.block;

import com.dtteam.dtbop.DynamicTreesBOP;
import com.dtteam.dynamictrees.api.registry.TypedRegistry;
import com.dtteam.dynamictrees.block.leaves.DynamicLeavesBlock;
import com.dtteam.dynamictrees.block.leaves.LeavesProperties;
import com.dtteam.dynamictrees.block.leaves.ScruffyLeavesProperties;
import com.dtteam.dynamictrees.utility.CoordUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

public class CobwebLeavesProperties extends ScruffyLeavesProperties {
    /** The steps of a vine, the hit of grass: {@code data/dtbop/block_sound_set/cobweb.json}. */
    private static final ResourceKey<BlockSoundSet> SOUNDS = ResourceKey.create(Registries.BLOCK_SOUND_SET, DynamicTreesBOP.location("cobweb"));

    public static final TypedRegistry.EntryType<LeavesProperties> TYPE = TypedRegistry.newType(CobwebLeavesProperties::new);

    public CobwebLeavesProperties(Identifier registryName) {
        super(registryName);
    }

    public String getBlockRegistryNameSuffix() {
        return "_web";
    }

    private float leafChance = 0.66f;
    private int maxHydro = 1;

    @Override public void setLeafChance (float leafChance){
        this.leafChance = leafChance;
    }
    @Override public void setMaxHydro (int maxHydro) {
        this.maxHydro = maxHydro;
    }

    @Override
    protected @NotNull DynamicLeavesBlock createDynamicLeaves(BlockBehaviour.Properties properties) {
        return new DynamicLeavesBlock(getBlockRegistryName(), this, properties) {
            @Override
            public void fallOn(Level level, BlockState blockState, BlockPos pos, Entity entity, double fallDistance) {
            }

            @Override
            protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effectApplier, boolean isPrecise) {
                entity.makeStuckInBlock(state, new Vec3(0.25D, 0.05F, 0.25D));
            }

            @Override
            protected @NotNull Optional<ResourceKey<BlockSoundSet>> getSounds(@NotNull BlockState state) {
                return Optional.of(SOUNDS);
            }

            public int getHydrationLevelFromNeighbors(LevelAccessor level, BlockPos pos, LeavesProperties leavesProperties) {
                int hydro = super.getHydrationLevelFromNeighbors(level, pos, leavesProperties);
                if (hydro <= maxHydro){
                    int hash = CoordUtils.coordHashCode(pos, 2) % 1000;
                    float rand = hash / 1000f;
                    if (rand >= leafChance) return 0;
                }
                return hydro;
            }
        };
    }
}
