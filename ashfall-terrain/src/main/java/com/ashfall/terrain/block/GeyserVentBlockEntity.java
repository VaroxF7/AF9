package com.ashfall.terrain.block;

import com.ashfall.terrain.util.GameMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.ashfall.terrain.TerraHotSpringBlocks;

/**
 * The clock of a geyser. It keeps no data: when it erupts follows from the world's time and its place, so every player sees the same eruption and the server
 * has nothing to tick.
 */
public class GeyserVentBlockEntity extends BlockEntity {
    /** ticks from one eruption to the next: this plus up to the second */
    private static final int REST = 1100, REST_SPREAD = 1500;
    private static final int ERUPTION = 170;

    public GeyserVentBlockEntity(BlockPos pos, BlockState state) {
        super(TerraHotSpringBlocks.GEYSER_VENT_ENTITY.get(), pos, state);
    }

    /** How far the eruption is, 0..1, or below 0 while the geyser rests. */
    static float eruption(long gameTime, BlockPos pos) {
        int hash = Mth.murmurHash3Mixer(pos.hashCode());
        int period = ERUPTION + REST + Math.floorMod(hash, REST_SPREAD);
        long t = Math.floorMod(gameTime + (hash >>> 8), (long) period);
        return t < ERUPTION ? t / (float) ERUPTION : -1.0f;
    }

    static void clientTick(Level level, BlockPos pos, BlockState state, GeyserVentBlockEntity vent) {
        BlockPos above = pos.above();
        if (level.getBlockState(above).isSolidRender()) return; // built over
        RandomSource rand = level.getRandom();
        double x = pos.getX() + 0.5, y = pos.getY() + 1.02, z = pos.getZ() + 0.5;
        float t = eruption(level.getGameTime(), pos);
        if (t < 0.0f) {
            if (rand.nextInt(5) == 0) {
                level.addParticle(TerraHotSpringBlocks.STEAM.get(), x + (rand.nextDouble() - 0.5) * 0.4, y, z + (rand.nextDouble() - 0.5) * 0.4, 0.0, 0.05, 0.0);
            }
            return;
        }
        // splutters, stands tall, sinks back
        float strength = GameMath.clamp(t * 6.0f, 0.15f, 1.0f) * GameMath.clamp((1.0f - t) * 3.5f, 0.0f, 1.0f);
        if (t == 0.0f) level.playLocalSound(x, y, z, SoundEvents.GENERIC_SPLASH, SoundSource.AMBIENT, 0.35f, 0.6f, false);
        // quiet, and not so often that many of them sound at once (Janne, 2027-01-01: far too loud)
        if (level.getGameTime() % 24 == 0) {
            level.playLocalSound(x, y, z, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.AMBIENT, 0.25f * strength, 0.6f + rand.nextFloat() * 0.2f, false);
        }
        for (int i = 0; i < 7; i++) {
            double spread = 0.03 + 0.05 * rand.nextDouble();
            double a = rand.nextDouble() * Math.PI * 2.0;
            // campfire-like puffs carry the plume, the fast white ones are the jet
            level.addParticle(ParticleTypes.POOF, x, y + rand.nextDouble(), z, Math.cos(a) * spread, strength * (0.5 + 1.1 * rand.nextDouble()), Math.sin(a) * spread);
            level.addParticle(ParticleTypes.SPLASH, x + Math.cos(a) * 0.7, y + rand.nextDouble() * 3.0 * strength, z + Math.sin(a) * 0.7, Math.cos(a) * 0.2, 0.3, Math.sin(a) * 0.2);
        }
        for (int i = 0; i < 3; i++) {
            level.addParticle(TerraHotSpringBlocks.STEAM.get(), x + (rand.nextDouble() - 0.5) * 0.6, y + rand.nextDouble() * 9.0 * strength, z + (rand.nextDouble() - 0.5) * 0.6,
                    (rand.nextDouble() - 0.5) * 0.03, 0.12 + 0.16 * strength * rand.nextDouble(), (rand.nextDouble() - 0.5) * 0.03);
        }
    }
}
