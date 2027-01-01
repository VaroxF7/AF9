package com.ashfall.terrain.block;

import com.ashfall.terrain.util.GameBlocks;
import net.minecraft.core.particles.BubbleColumnUpParticleOptions;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.ashfall.terrain.TerraSulfurBlocks;
import com.ashfall.terrain.block.PotentSulfurBlock.Activity;

/**
 * The gas and the geyser of {@link PotentSulfurBlock}, with the times and reach of Minecraft 26.2: a deeper pool rests longer and then throws its water higher and for longer.
 * The server decides when it erupts and writes that into the block state; what floats up in the jet is pushed on the side that moves it.
 */
public class PotentSulfurBlockEntity extends BlockEntity {
    private static final int DEEPEST = 4;
    /** height of the jet, for each block of water */
    private static final int HEIGHT = 5;
    /** shortest rest and shortest eruption by depth of the water (seconds) */
    private static final int[] REST = {15, 25, 35, 45}, REST_MORE = {15, 15, 15, 15}, ERUPTION = {1, 2, 3, 4};
    private static final int CHECK = 20;
    private static final int GAS_REACH = 3, NAUSEA = 80;
    private static final DustParticleOptions GAS = new DustParticleOptions(0xCCD65C, 1.3F);

    /** ticks until the geyser changes from rest to eruption or back; 0 when no time has been set */
    private int ticksLeft;

    public PotentSulfurBlockEntity(BlockPos pos, BlockState state) {
        super(TerraSulfurBlocks.POTENT_SULFUR_ENTITY.get(), pos, state);
    }

    /** Blocks of still water over it, with room for gas above them; 0 when it is dry, buried or too deep. */
    private static int water(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos at = pos.mutable();
        for (int depth = 0; depth <= DEEPEST; depth++) {
            BlockState s = level.getBlockState(at.move(0, 1, 0));
            if (s.is(Blocks.WATER) && s.getValue(LiquidBlock.LEVEL) == 0) continue;
            return s.isAir() ? depth : 0;
        }
        return 0;
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, PotentSulfurBlockEntity self) {
        boolean check = Math.floorMod(level.getGameTime() + pos.hashCode(), CHECK) == 0;
        if (self.ticksLeft > 1) self.ticksLeft--;
        else if (self.ticksLeft == 1) check = true;
        Activity now = state.getValue(PotentSulfurBlock.ACTIVITY);
        if (!check && now != Activity.ERUPTING) return;
        int water = water(level, pos);
        if (check) {
            Activity next = self.next(level, pos, now, water);
            if (next != now) {
                level.setBlock(pos, state.setValue(PotentSulfurBlock.ACTIVITY, next), Block.UPDATE_CLIENTS);
                if (next == Activity.ERUPTING) {
                    level.playSound(null, pos.above(water), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.BLOCKS, 0.35F, 0.6F);
                    level.playSound(null, pos.above(water), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.2F, 0.5F);
                }
                now = next;
            }
            if (now != Activity.DRY) gas(level, pos.above(water));
        }
        if (now == Activity.ERUPTING) push(level, pos, water);
    }

    private Activity next(Level level, BlockPos pos, Activity now, int water) {
        BlockState below = level.getBlockState(pos.below());
        boolean lava = below.is(Blocks.LAVA) && below.getValue(LiquidBlock.LEVEL) == 0;
        if (water == 0 || lava || !below.is(Blocks.MAGMA_BLOCK)) {
            this.ticksLeft = 0;
            return water == 0 ? Activity.DRY : lava ? Activity.ERUPTING : Activity.BUBBLING; // on lava it never rests
        }
        if (this.ticksLeft > 1) return now == Activity.DRY ? Activity.BUBBLING : now;
        boolean erupt = this.ticksLeft == 1 && now == Activity.BUBBLING;
        int i = water - 1;
        this.ticksLeft = 20 * (erupt ? ERUPTION[i] : REST[i]) + level.getRandom().nextInt(20 * (erupt ? 1 : REST_MORE[i]) + 1) + 1;
        setChanged();
        return erupt ? Activity.ERUPTING : Activity.BUBBLING;
    }

    /** The gas makes whoever swims near the vent dizzy. */
    private static void gas(Level level, BlockPos surface) {
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(surface).inflate(GAS_REACH), EntitySelector.NO_CREATIVE_OR_SPECTATOR)) {
            if (p.isInWater()) p.addEffect(new MobEffectInstance(MobEffects.NAUSEA, NAUSEA, 0, false, false, true));
        }
    }

    /** Lifts what is in the jet; a roof ends it. */
    private static void push(Level level, BlockPos pos, int water) {
        int height = jet(level, pos, water);
        if (height == 0) return;
        AABB jet = new AABB(pos.getX() + 0.05, pos.getY() + 1, pos.getZ() + 0.05, pos.getX() + 0.95, pos.getY() + 1 + height, pos.getZ() + 0.95);
        for (Entity e : level.getEntities((Entity) null, jet, EntitySelector.NO_SPECTATORS)) {
            if (e instanceof Player p && p.getAbilities().flying) continue;
            e.resetFallDistance();
            if (!e.isLocalInstanceAuthoritative() || e.isPassenger()) continue;
            Vec3 v = e.getDeltaMovement();
            e.setDeltaMovement(v.x * 0.9, Math.min(Math.max(v.y, 0.0) + 0.16, 0.9), v.z * 0.9);
        }
    }

    private static int jet(Level level, BlockPos pos, int water) {
        BlockPos.MutableBlockPos at = pos.mutable();
        int height = 0;
        while (height < water + water * HEIGHT && !GameBlocks.blocksMotion(level.getBlockState(at.move(0, 1, 0)))) height++;
        return water == 0 ? 0 : height;
    }

    static void clientTick(Level level, BlockPos pos, BlockState state, PotentSulfurBlockEntity self) {
        Activity now = state.getValue(PotentSulfurBlock.ACTIVITY);
        if (now == Activity.DRY) return;
        RandomSource random = level.getRandom();
        int water = water(level, pos);
        if (water == 0) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 1, z = pos.getZ() + 0.5, top = y + water;
        if (random.nextInt(3) == 0) {
            level.addAlwaysVisibleParticle(new BubbleColumnUpParticleOptions(0.0F), x + spread(random, 0.7), y + random.nextDouble() * 0.5, z + spread(random, 0.7), 0.0, 0.04, 0.0);
        }
        if (random.nextInt(4) == 0) {
            level.addParticle(GAS, x + spread(random, 2.4), top + 0.1 + random.nextDouble() * 0.9, z + spread(random, 2.4), 0.0, 0.02, 0.0);
        }
        if (random.nextInt(90) == 0) {
            level.playLocalSound(x, top, z, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.4F, 0.6F + random.nextFloat() * 0.4F, false);
        }
        if (now != Activity.ERUPTING) return;
        push(level, pos, water);
        int height = jet(level, pos, water) - water;
        double speed = Math.sqrt(0.09 * height); // about what a drop needs to rise this high
        for (int i = 0; i < 5 + 2 * water; i++) {
            level.addAlwaysVisibleParticle(ParticleTypes.CLOUD, true, x + spread(random, 0.5), top + random.nextDouble() * height * 0.7, z + spread(random, 0.5),
                    spread(random, 0.04), 0.25 * speed, spread(random, 0.04));
            level.addAlwaysVisibleParticle(ParticleTypes.FALLING_WATER, true, x + spread(random, 1.4), top + height * (0.4 + 0.6 * random.nextDouble()), z + spread(random, 1.4), 0.0, 0.0, 0.0);
            level.addParticle(ParticleTypes.SPLASH, x + spread(random, 1.8), top + 0.1, z + spread(random, 1.8), 0.0, 0.2, 0.0);
        }
        if (random.nextInt(24) == 0) { // quiet, and seldom several at once
            level.playLocalSound(x, top, z, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 0.25F, 0.7F + random.nextFloat() * 0.2F, false);
        }
    }

    /** a value around 0, {@code width} wide in all */
    private static double spread(RandomSource random, double width) {
        return (random.nextDouble() - 0.5) * width;
    }

    @Override
    protected void saveAdditional(ValueOutput tag) {
        super.saveAdditional(tag);
        tag.putInt("TicksLeft", this.ticksLeft);
    }

    @Override
    protected void loadAdditional(ValueInput tag) {
        super.loadAdditional(tag);
        this.ticksLeft = tag.getIntOr("TicksLeft", 0);
    }
}
