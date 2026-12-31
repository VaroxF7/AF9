package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A glowing crystal; now and then a mote of teal light drifts away from it. */
public class GlowCrystalBlock extends AmethystClusterBlock {
    private final int rarity;

    /** @param rarity a mote in one of this many animation ticks, 0 for none */
    public GlowCrystalBlock(int height, int inset, int rarity, Properties properties) {
        super(height, 16 - 2 * inset, properties); // the game takes the width now
        this.rarity = rarity;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (this.rarity <= 0 || random.nextInt(this.rarity) != 0) return;
        double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 2.2, y = pos.getY() + 0.4 + random.nextDouble() * 1.4;
        double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 2.2;
        level.addParticle(ParticleTypes.GLOW, x, y, z, 0.0, 0.0, 0.0);
    }
}
