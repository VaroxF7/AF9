package com.ashfall.core.datacenter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * The evaporation effect: the steam the Evaporation Tower's rotor holder exhausts, a column of white puffs that rises
 * from the middle of the roof and drifts a little, with water condensate (droplets) thrown up and falling back round the rotor. The counterpart of the muffler hatch's smoke; client side only
 * (it adds particles to the level, which only the client keeps).
 */
public final class EvaporationEffect {

    private EvaporationEffect() {}

    /** Called every frame tick of a working tower, above the rotor holder at {@code holder}. */
    public static void emit(Level level, BlockPos holder, RandomSource random) {
        if (!level.isClientSide()) return;
        double x = holder.getX() + 0.5, y = holder.getY() + 1.1, z = holder.getZ() + 0.5;
        for (int i = 0; i < 3; i++) {
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, false, x + (random.nextDouble() - 0.5) * 0.7, y,
                    z + (random.nextDouble() - 0.5) * 0.7, (random.nextDouble() - 0.5) * 0.01,
                    0.06 + random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.01);
        }
        level.addParticle(ParticleTypes.CLOUD, true, false, x + (random.nextDouble() - 0.5) * 0.5, y + 0.3,
                z + (random.nextDouble() - 0.5) * 0.5, 0, 0.09, 0);
        // the water condensate: droplets thrown up with the steam that fall back round the rotor
        for (int i = 0; i < 4; i++) {
            double dx = (random.nextDouble() - 0.5) * 1.6, dz = (random.nextDouble() - 0.5) * 1.6;
            level.addParticle(ParticleTypes.SPLASH, true, false, x + dx * 0.4, y - 0.1, z + dz * 0.4, dx * 0.05,
                    0.12 + random.nextDouble() * 0.1, dz * 0.05);
            level.addParticle(ParticleTypes.FALLING_WATER, true, false, x + dx, y + 0.4 + random.nextDouble() * 0.8, z + dz, 0,
                    0, 0);
        }
    }
}
