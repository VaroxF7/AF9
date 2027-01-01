package com.ashfall.core.space;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The cloud of a gas giant (Zephyr, Kronos) and the plasma of the Sun (Helios): a translucent block the dimensions'
 * noise settings (data/ashfall/worldgen/noise_settings) fill the floating islands and the sea of cloud with. A cloud
 * catches a fall and throws the faller back up a little, as the Aether's clouds do; the plasma burns instead.
 */
public class GasCloudBlock extends HalfTransparentBlock {

    private final boolean burns;

    public GasCloudBlock(Properties properties, boolean burns) {
        super(properties);
        this.burns = burns;
    }

    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance) {
        // a cloud takes the fall (the plasma too: the burn is the harm there)
        entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
    }

    @Override
    public float getBounceRestitution(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (burns) return 0;
        return entity instanceof LivingEntity ? 0.45f : 0.3f;
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (burns && !level.isClientSide() && entity instanceof LivingEntity && !entity.fireImmune()) {
            entity.igniteForSeconds(4);
        }
    }
}
