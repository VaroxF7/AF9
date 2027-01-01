package com.ashfall.terrain.entity;

import com.ashfall.terrain.util.GameMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.StandardLookControl;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The larger animals of the open sea. What tells a whale from a jellyfish is its {@link Traits}: how it moves, how deep it keeps, whether it has to come up
 * for air. They steer straight for points in open water instead of searching paths, which is cheap enough to have many of them and looks calmer: they swim
 * where they look, turn in wide arcs and let go of a goal they cannot reach. Only sharks and walruses fight back; nothing here hunts the player.
 */
public class SeaAnimal extends WaterAnimal {

    /** SWIM: fish and whales; GLIDE: rays, which bank; DRIFT: jellyfish; CRAWL: crabs on the sea floor. */
    public enum Way { SWIM, GLIDE, DRIFT, CRAWL }

    /**
     * @param speed     blocks per tick at an easy pace
     * @param turn      degrees it can turn in a tick
     * @param shallow   blocks of water it wants over itself
     * @param deep      the deepest it goes
     * @param floor     keeps close to the sea floor
     * @param airEvery  ticks between two breaths, 0 for everything with gills
     * @param breach    may jump out of the water on its way up
     * @param bite      damage of its bite when it was attacked, 0 for the peaceful
     * @param sting     damage and seconds of poison for whoever touches it
     * @param length    blocks from nose to tail, for the camera and for keeping off walls
     */
    public record Traits(Way way, double health, float speed, float turn, int shallow, int deep, boolean floor, int airEvery, boolean breach, float bite, float sting, float length,
            SoundEvent voice, float pitch) {}

    private final Traits traits;

    /** where it is heading, only on the server */
    private Vec3 heading;
    private int patience, sinceAir, sinceBite;
    private boolean rising, leaping;

    /** Animation, only on the client: how far the tail has beaten, how much the body bends and how fast it goes. */
    public float beat, beatBefore, bend, bendBefore, effort;

    public SeaAnimal(EntityType<? extends SeaAnimal> type, Level level, Traits traits) {
        super(type, level);
        this.traits = traits;
        this.sinceAir = traits.airEvery > 0 ? this.random.nextInt(traits.airEvery) : 0;
        this.lookControl = new StandardLookControl(this) { // it looks where it swims; the usual one levels the head again every tick
            @Override
            public void tick() {}
        };
        if (traits.bite > 0.0F) this.targetSelector.addGoal(0, new HurtByTargetGoal(this));
    }

    public Traits traits() {
        return this.traits;
    }

    public static AttributeSupplier.Builder attributes(Traits t) {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, t.health).add(Attributes.MOVEMENT_SPEED, t.speed).add(Attributes.ATTACK_DAMAGE, t.bite)
                .add(Attributes.FOLLOW_RANGE, 24.0D).add(Attributes.STEP_HEIGHT, t.way == Way.CRAWL ? 1.25D : 0.6D).add(Attributes.KNOCKBACK_RESISTANCE, t.length > 6.0F ? 1.0D : t.length > 2.5F ? 0.6D : 0.0D);
    }

    // ------------------------------------------------------------------ moving

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (this.traits.airEvery > 0) this.sinceAir++;
        if (this.sinceBite > 0) this.sinceBite--;
        if (!isInWater() || this.leaping) return;
        if (this.traits.way == Way.DRIFT) {
            drift();
            return;
        }
        LivingEntity foe = getTarget();
        if (foe != null && (!foe.isAlive() || !foe.isInWater() || distanceToSqr(foe) > 900.0D)) {
            setTarget(null);
            foe = null;
        }
        if (foe != null) {
            this.heading = foe.getEyePosition();
            this.patience = 20;
            if (this.sinceBite == 0 && getBoundingBox().inflate(0.9D).intersects(foe.getBoundingBox())) {
                this.sinceBite = 25;
                doHurtTarget(level, foe);
            }
        } else if (breathe()) {
            // on the way up
        } else if (this.heading == null || --this.patience <= 0 || this.heading.distanceToSqr(position()) < Mth.square(1.5D + this.traits.length * 0.3D)) {
            chooseHeading(false);
        }
        steer(foe != null ? 1.9F : this.hurtTime > 0 || getLastHurtByMob() != null && this.tickCount - getLastHurtByMobTimestamp() < 120 ? 2.1F : 1.0F);
    }

    /** Takes a whale up when its breath runs out; true while that has the word. */
    private boolean breathe() {
        if (this.traits.airEvery == 0 || this.sinceAir < this.traits.airEvery) return false;
        BlockPos pos = blockPosition();
        int top = surfaceAbove(pos.getX(), pos.getY(), pos.getZ());
        if (!this.rising) {
            if (top < 0) { // ice overhead: swim on and look again
                this.sinceAir -= 60;
                return false;
            }
            this.rising = true;
            this.patience = 400;
        }
        if (--this.patience <= 0) {
            this.rising = false;
            this.sinceAir -= 200;
            return false;
        }
        Vec3 look = Vec3.directionFromRotation(0.0F, getYRot());
        this.heading = new Vec3(getX() + look.x * 9.0D, (top < 0 ? getY() + 6.0D : top) + 1.5D, getZ() + look.z * 9.0D);
        if (top >= 0 && getBoundingBox().maxY > top - 0.25D) {
            this.rising = false;
            this.sinceAir = 0;
            this.heading = null;
            blow();
        } else if (top >= 0 && this.traits.breach && getBoundingBox().maxY > top - 4.5D && this.random.nextInt(60) == 0 && floorBelow(pos.getX(), pos.getY(), pos.getZ()) < top - 16) {
            this.rising = false;
            this.sinceAir = 0;
            this.heading = null;
            this.leaping = true;
            setDeltaMovement(look.x * 0.42D, 1.02D, look.z * 0.42D);
            this.needsSync = true;
        }
        return this.rising;
    }

    private void blow() {
        if (!(level() instanceof ServerLevel server)) return;
        Vec3 look = Vec3.directionFromRotation(0.0F, getYRot());
        double x = getX() + look.x * this.traits.length * 0.32D, z = getZ() + look.z * this.traits.length * 0.32D, y = getBoundingBox().maxY + 0.3D;
        int size = Mth.ceil(this.traits.length);
        for (int i = 0; i < size; i++) {
            server.sendParticles(ParticleTypes.CLOUD, x, y + i * 0.28D, z, 3, 0.04D * i, 0.12D, 0.04D * i, 0.015D);
        }
        server.sendParticles(ParticleTypes.SPLASH, x, y, z, size * 6, 0.5D, 0.1D, 0.5D, 0.1D);
        playSound(SoundEvents.HORSE_BREATHE, 0.6F + size * 0.12F, 0.5F);
    }

    /** A new point to swim to, ahead rather than behind, in water that can be reached in a straight line. */
    private void chooseHeading(boolean away) {
        this.heading = null;
        double reach = 10.0D + this.traits.length * 2.2D;
        for (int i = 0; i < 7; i++) {
            float yaw = getYRot() + (float) this.random.nextGaussian() * (28.0F + i * 28.0F) + (away ? 180.0F : 0.0F);
            double far = reach * (this.traits.floor ? 0.6D : 1.0D) * (0.5D + this.random.nextDouble());
            Vec3 way = Vec3.directionFromRotation(0.0F, yaw);
            int x = Mth.floor(getX() + way.x * far), z = Mth.floor(getZ() + way.z * far);
            if (!level().hasChunkAt(new BlockPos(x, blockPosition().getY(), z))) continue;
            int y = wantedHeight(x, z);
            if (y == Integer.MIN_VALUE) continue;
            Vec3 to = new Vec3(x + 0.5D, y + 0.1D, z + 0.5D);
            if (this.traits.way != Way.CRAWL && blocked(to)) continue;
            this.heading = to;
            this.patience = (int) (far / Math.max(0.02F, this.traits.speed) * 1.6D) + 40;
            return;
        }
        this.patience = 30;
    }

    /** The height to swim at over a column, or MIN_VALUE where there is no water for it. */
    private int wantedHeight(int x, int z) {
        int y = blockPosition().getY();
        int step = this.traits.floor ? 5 : 9;
        for (int i = 0; i <= step && !water(x, y, z); i++) {
            if (water(x, y + i, z)) y += i;
            else if (water(x, y - i, z)) y -= i;
        }
        if (!water(x, y, z)) return Integer.MIN_VALUE;
        int bottom = floorBelow(x, y, z), top = y, room = Mth.ceil(getBbHeight());
        while (top - y < 48 && water(x, top + 1, z)) top++;
        if (this.traits.way == Way.CRAWL) return bottom;
        if (top - bottom < room + 1) return Integer.MIN_VALUE;
        if (this.traits.floor) return Math.min(bottom + 1 + this.random.nextInt(3), top - room);
        int sea = level().getSeaLevel(), high = Math.min(top - room, sea - this.traits.shallow - room), low = Math.max(bottom + 2 + room / 2, sea - this.traits.deep);
        if (high < low) return GameMath.clamp((high + low) / 2, bottom + 1, Math.max(bottom + 1, top - room));
        // most swim within reach of where they are, so that they do not saw up and down
        return GameMath.clamp(y + Mth.floor(this.random.nextGaussian() * 5.0D), low, high);
    }

    private boolean water(int x, int y, int z) {
        return level().getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER);
    }

    private int floorBelow(int x, int y, int z) {
        int low = y;
        while (y - low < 60 && water(x, low - 1, z)) low--;
        return low;
    }

    /** The height of the open surface over a place, -1 below ice or rock. */
    private int surfaceAbove(int x, int y, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        while (level().getFluidState(pos).is(FluidTags.WATER)) pos.move(0, 1, 0);
        return level().getBlockState(pos).isAir() ? pos.getY() : -1;
    }

    private boolean blocked(Vec3 to) {
        Vec3 from = getBoundingBox().getCenter();
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS;
    }

    /** Turns towards the heading and swims where it looks. */
    private void steer(float hurry) {
        if (this.heading == null) {
            setSpeed(0.0F);
            return;
        }
        double dx = this.heading.x - getX(), dy = this.heading.y - getY(), dz = this.heading.z - getZ(), flat = Math.sqrt(dx * dx + dz * dz);
        boolean crawl = this.traits.way == Way.CRAWL;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F + (crawl ? 90.0F : 0.0F); // crabs walk sideways
        float pitch = crawl ? 0.0F : GameMath.clamp((float) (-Mth.atan2(dy, flat) * Mth.RAD_TO_DEG), -38.0F, 38.0F);
        float turn = this.traits.turn * hurry;
        setYRot(Mth.approachDegrees(getYRot(), yaw, turn));
        setXRot(Mth.approachDegrees(getXRot(), pitch, turn * 0.6F));
        this.yBodyRot = this.yHeadRot = getYRot();
        float off = Math.abs(Mth.wrapDegrees(yaw - getYRot()));
        setSpeed(Mth.lerp(0.08F, getSpeed(), (float) getAttributeValue(Attributes.MOVEMENT_SPEED) * hurry * (off > 80.0F ? 0.55F : 1.0F)));
        if (this.horizontalCollision && this.random.nextInt(8) == 0) chooseHeading(true);
    }

    /** A bell that contracts every few seconds and sinks in between. */
    private void drift() {
        int beat = 44 + getId() % 17;
        if ((this.tickCount + getId() * 7) % beat != 0) return;
        BlockPos pos = blockPosition();
        int depth = level().getSeaLevel() - pos.getY(), floor = pos.getY() - floorBelow(pos.getX(), pos.getY(), pos.getZ());
        double up = floor < 3 + this.traits.length || depth > this.traits.deep ? 0.13D : depth < this.traits.shallow ? 0.0D : 0.045D + this.random.nextDouble() * 0.045D;
        float yaw = getYRot() + (float) this.random.nextGaussian() * 25.0F;
        setYRot(yaw);
        this.yBodyRot = this.yHeadRot = yaw;
        Vec3 way = Vec3.directionFromRotation(0.0F, yaw).scale(this.horizontalCollision ? -0.05D : 0.035D);
        setDeltaMovement(getDeltaMovement().add(way.x, up, way.z));
    }

    @Override
    public void travel(Vec3 input) {
        if (!isEffectiveAi() || !isInWater() && !this.leaping) {
            super.travel(input);
            return;
        }
        Vec3 move = getDeltaMovement();
        if (this.leaping) {
            move(MoverType.SELF, move);
            Vec3 next = new Vec3(move.x * 0.99D, move.y - 0.055D, move.z * 0.99D);
            setDeltaMovement(next);
            setXRot(Mth.approachDegrees(getXRot(), (float) (-Mth.atan2(next.y, 0.5D) * Mth.RAD_TO_DEG), 4.0F));
            if (move.y < 0.0D && isInWater()) splashDown();
            return;
        }
        switch (this.traits.way) {
            case DRIFT -> {
                move(MoverType.SELF, move);
                setDeltaMovement(move.x * 0.95D, move.y * 0.95D - 0.0011D, move.z * 0.95D);
            }
            case CRAWL -> {
                Vec3 step = Vec3.directionFromRotation(0.0F, getYRot() - 90.0F).scale(getSpeed());
                move(MoverType.SELF, new Vec3(step.x, move.y, step.z));
                setDeltaMovement(step.x, this.horizontalCollision && this.heading != null && this.heading.y > getY() + 0.5D ? 0.09D : Math.max(-0.22D, move.y - 0.02D), step.z);
            }
            default -> {
                move(MoverType.SELF, move);
                Vec3 wanted = calculateViewVector(getXRot(), getYRot()).scale(getSpeed());
                setDeltaMovement(getDeltaMovement().lerp(wanted, 0.1D));
            }
        }
        calculateEntityAnimation(this.traits.way != Way.CRAWL);
    }

    private void splashDown() {
        this.leaping = false;
        setDeltaMovement(getDeltaMovement().multiply(0.6D, 0.5D, 0.6D));
        if (level() instanceof ServerLevel server) {
            double top = level().getSeaLevel() + 0.1D, r = this.traits.length * 0.3D;
            server.sendParticles(ParticleTypes.SPLASH, getX(), top, getZ(), 220, r, 0.3D, r, 0.4D);
            server.sendParticles(ParticleTypes.CLOUD, getX(), top, getZ(), 50, r, 0.4D, r, 0.05D);
        }
        playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2.4F, 0.5F);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        this.beatBefore = this.beat;
        this.bendBefore = this.bend;
        float pace = (float) position().subtract(this.xo, this.yo, this.zo).length();
        this.effort = Mth.lerp(0.1F, this.effort, GameMath.clamp(pace / this.traits.speed, 0.0F, 2.2F));
        this.beat += (0.35F + 0.65F * this.effort) / (2.2F + this.traits.length * 1.1F);
        this.bend = Mth.lerp(0.08F, this.bend, GameMath.clamp(Mth.wrapDegrees(getYRot() - this.yRotO) / Math.max(0.5F, this.traits.turn), -1.0F, 1.0F));
    }

    // ------------------------------------------------------------------ everything else

    @Override
    public void playerTouch(Player player) {
        super.playerTouch(player);
        if (this.traits.way == Way.DRIFT && this.traits.sting > 0.0F) sting(player);
    }

    private void sting(LivingEntity victim) {
        if (level() instanceof ServerLevel server && isAlive() && victim.hurtServer(server, damageSources().mobAttack(this), this.traits.sting)) {
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), this);
        }
    }

    /** A ray keeps its sting for whoever hits it from close by. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && this.traits.way == Way.GLIDE && this.traits.sting > 0.0F && source.getDirectEntity() instanceof LivingEntity attacker && distanceToSqr(attacker) < 9.0D) sting(attacker);
        if (hurt) this.heading = null;
        return hurt;
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        return false;
    }

    /** For the renderer: the big ones are far longer than their hit box. */
    public AABB sightBox() {
        return getBoundingBox().inflate(this.traits.length * 0.6D);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double reach = 64.0D + this.traits.length * 14.0D;
        return distance < reach * reach * getViewScale() * getViewScale();
    }

    @Override
    public int getMaxSpawnClusterSize() {
        return this.traits.length > 3.0F ? 3 : 6;
    }

    @Override
    public int getMaxHeadXRot() {
        return 60;
    }

    @Override
    public boolean isPushable() {
        return this.traits.length < 3.0F && super.isPushable();
    }

    @Override
    public int getAmbientSoundInterval() {
        return 500;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return isInWater() ? this.traits.voice : null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return this.traits.airEvery > 0 ? SoundEvents.DOLPHIN_HURT : this.traits.way == Way.DRIFT ? SoundEvents.SLIME_HURT_SMALL : this.traits.way == Way.CRAWL ? SoundEvents.TURTLE_HURT
                : SoundEvents.COD_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return this.traits.airEvery > 0 ? SoundEvents.DOLPHIN_DEATH : this.traits.way == Way.DRIFT ? SoundEvents.SLIME_DEATH_SMALL : this.traits.way == Way.CRAWL ? SoundEvents.TURTLE_DEATH
                : SoundEvents.COD_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return this.traits.pitch * (0.94F + this.random.nextFloat() * 0.12F);
    }

    @Override
    protected float getSoundVolume() {
        return this.traits.length > 6.0F ? 3.0F : 0.7F;
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }
}
