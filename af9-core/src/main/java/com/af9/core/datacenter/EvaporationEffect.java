package com.af9.core.datacenter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * The evaporation effect: the steam the Evaporation Tower's rotor holder exhausts, a column of white puffs that rises
 * from the middle of the roof and drifts a little. The counterpart of the muffler hatch's smoke; client side only
 * (it adds particles to the level, which only the client keeps).
 */
public final class EvaporationEffect {

    private EvaporationEffect() {}

    /** Called every frame tick of a working tower, above the rotor holder at {@code holder}. */
    public static void emit(Level level, BlockPos holder, RandomSource random) {
        if (!level.isClientSide) return;
        double x = holder.getX() + 0.5, y = holder.getY() + 1.1, z = holder.getZ() + 0.5;
        for (int i = 0; i < 3; i++) {
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x + (random.nextDouble() - 0.5) * 0.7, y,
                    z + (random.nextDouble() - 0.5) * 0.7, (random.nextDouble() - 0.5) * 0.01,
                    0.06 + random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.01);
        }
        level.addParticle(ParticleTypes.CLOUD, true, x + (random.nextDouble() - 0.5) * 0.5, y + 0.3,
                z + (random.nextDouble() - 0.5) * 0.5, 0, 0.09, 0);
    }
}
