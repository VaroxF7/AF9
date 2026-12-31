package com.ashfall.terrain.entity;

import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.ToolActions;
import com.ashfall.terrain.TerraSulfurBlocks;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Sulfur Cube, after the creature of Minecraft 26.2, written for Terra: it hops about its caves and hurts nobody. A grown one swallows a full block that it is given or that
 * lies on the ground; with a block inside it sits still, can hardly be hurt, and flies and bounces like a ball when it is hit, in a way that depends on the block. Shears take the
 * block out again, a bucket carries the cube. When a grown cube dies it falls into two small ones, and a small one grows up in a Minecraft day.
 */
public class SulfurCube extends Slime {
    private static final EntityDataAccessor<Optional<BlockState>> BLOCK = SynchedEntityData.defineId(SulfurCube.class, EntityDataSerializers.OPTIONAL_BLOCK_STATE);
    /** ticks until the TNT inside goes off, 0 when it is not lit */
    private static final EntityDataAccessor<Integer> FUSE = SynchedEntityData.defineId(SulfurCube.class, EntityDataSerializers.INT);
    public static final int SMALL = 1, GROWN = 2;
    private static final int GROW_UP = 24000, FUSE_TIME = 120;

    /** How a cube flies with a block inside: the first kind that takes the block counts. */
    public enum Kind {
        EXPLOSIVE(0f, .5f, .3f, .1f, true, s -> s.is(Blocks.TNT)),
        HOT(0f, .5f, .3f, .1f, false, s -> s.is(Blocks.MAGMA_BLOCK)),
        COLD(.5f, .1f, .05f, .01f, true, s -> s.is(Blocks.BLUE_ICE)),
        FAST_SLIDING(.5f, .1f, .05f, .01f, true, s -> s.is(BlockTags.ICE) || s.is(Blocks.SNOW_BLOCK)),
        STICKY(-2f, 0f, 2f, .01f, false, s -> s.is(Blocks.HONEYCOMB_BLOCK) || s.is(Blocks.HONEY_BLOCK)),
        HIGH_RESISTANCE(.7f, .2f, 1f, .01f, false, s -> s.is(BlockTags.SOUL_FIRE_BASE_BLOCKS)),
        LIGHT(-1f, 1f, .3f, 1.8f, true, s -> s.is(BlockTags.WOOL)),
        SLOW_SLIDING(.8f, .1f, .05f, .01f, true, s -> s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM)),
        SLOW_FLAT(.5f, .4f, .4f, .1f, false, s -> s.is(Tags.Blocks.STORAGE_BLOCKS)),
        FAST_FLAT(-1f, .5f, .2f, .01f, false, s -> s.is(BlockTags.MINEABLE_WITH_SHOVEL)),
        BOUNCY(-2f, .9f, .3f, .01f, true, s -> s.is(BlockTags.MINEABLE_WITH_AXE)),
        SLOW_BOUNCY(.4f, .6f, .3f, .05f, false, s -> s.is(BlockTags.MINEABLE_WITH_PICKAXE)),
        REGULAR(-1f, .5f, .3f, .1f, true, s -> true);

        /** share of a hit it swallows (below 0: it flies further), speed kept at a wall, how much the ground and the air slow it, whether it swims */
        final float resistance, bounce, friction, drag;
        final boolean floats;
        private final Predicate<BlockState> takes;

        Kind(float resistance, float bounce, float friction, float drag, boolean floats, Predicate<BlockState> takes) {
            this.resistance = resistance;
            this.bounce = bounce;
            this.friction = friction;
            this.drag = drag;
            this.floats = floats;
            this.takes = takes;
        }

        public static Kind of(BlockState block) {
            for (Kind k : values()) if (k.takes.test(block)) return k;
            return REGULAR;
        }
    }

    private int age;
    /** how the ball has rolled, at the last two ticks (client) */
    private final Quaternionf roll = new Quaternionf(), rollBefore = new Quaternionf();

    public SulfurCube(EntityType<? extends SulfurCube> type, Level level) {
        super(type, level);
        setCanPickUpLoot(true);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.targetSelector.removeAllGoals(goal -> true); // it hops about like a slime, but hunts nobody
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(BLOCK, Optional.empty());
        this.entityData.define(FUSE, 0);
    }

    // ---- the block inside

    public Optional<BlockState> block() {
        return this.entityData.get(BLOCK);
    }

    public boolean isBall() {
        return block().isPresent();
    }

    public int fuse() {
        return this.entityData.get(FUSE);
    }

    public void setBlock(Optional<BlockState> block) {
        this.entityData.set(BLOCK, block);
        this.entityData.set(FUSE, 0);
        if (block.isPresent()) setPersistenceRequired();
    }

    /** Full blocks without a memory of their own that can be broken. */
    private static Optional<BlockState> swallowable(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return Optional.empty();
        BlockState s = item.getBlock().defaultBlockState();
        boolean full = !s.hasBlockEntity() && s.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) >= 0 && s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return full || s.is(Blocks.HONEY_BLOCK) || s.is(Blocks.SOUL_SAND) ? Optional.of(s) : Optional.empty();
    }

    private boolean hungry() {
        return isAlive() && getSize() >= GROWN && !isBall();
    }

    private void swallow(BlockState block) {
        setBlock(Optional.of(block));
        playSound(SoundEvents.SLIME_BLOCK_PLACE, 1.0F, 0.8F);
        playSound(block.getSoundType().getPlaceSound(), 0.8F, 0.9F);
    }

    private void giveBack() {
        block().ifPresent(b -> spawnAtLocation(new ItemStack(b.getBlock())));
        setBlock(Optional.empty());
    }

    @Override
    public boolean wantsToPickUp(ItemStack stack) {
        return hungry() && swallowable(stack).isPresent();
    }

    @Override
    protected void pickUpItem(ItemEntity item) {
        Optional<BlockState> block = hungry() ? swallowable(item.getItem()) : Optional.empty();
        if (block.isEmpty()) return;
        onItemPickup(item);
        take(item, 1);
        item.getItem().shrink(1);
        if (item.getItem().isEmpty()) item.discard();
        swallow(block.get());
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        boolean server = !level().isClientSide;
        if (isBall() && held.canPerformAction(ToolActions.SHEARS_HARVEST)) {
            if (server) {
                giveBack();
                playSound(SoundEvents.SHEEP_SHEAR, 1.0F, 1.0F);
                held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (block().filter(b -> b.is(Blocks.TNT)).isPresent() && fuse() == 0 && (held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE))) {
            if (server) {
                light();
                if (held.is(Items.FIRE_CHARGE)) {
                    if (!player.getAbilities().instabuild) held.shrink(1);
                } else {
                    held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                }
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (held.is(Items.BUCKET) && getSize() >= GROWN && isAlive()) {
            if (server) {
                playSound(SoundEvents.BUCKET_FILL_FISH, 1.0F, 1.0F);
                ItemStack full = SulfurCubeBucketItem.of(this);
                player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, full, false));
                player.awardStat(Stats.ITEM_USED.get(Items.BUCKET));
                discard();
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (held.is(Items.SLIME_BALL) && getSize() < GROWN) {
            if (server) {
                this.age += GROW_UP / 10;
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(SoundEvents.SLIME_SQUISH_SMALL, 1.0F, 1.4F);
            } else {
                level().addParticle(ParticleTypes.HAPPY_VILLAGER, getRandomX(1.0), getRandomY() + 0.4, getRandomZ(1.0), 0.0, 0.0, 0.0);
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (hungry()) {
            Optional<BlockState> block = swallowable(held);
            if (block.isPresent()) {
                if (server) {
                    if (!player.getAbilities().instabuild) held.shrink(1);
                    swallow(block.get());
                }
                return InteractionResult.sidedSuccess(!server);
            }
        }
        return super.mobInteract(player, hand);
    }

    // ---- life

    @Override
    public void setSize(int size, boolean heal) {
        super.setSize(size, heal);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(getSize() >= GROWN ? 8.0 : 4.0);
        if (heal) setHealth(getMaxHealth());
        this.xpReward = 1;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason, SpawnGroupData group, CompoundTag tag) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, group, tag);
        setSize(level.getRandom().nextInt(4) == 0 ? SMALL : GROWN, true);
        return data;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason == RemovalReason.KILLED && getSize() >= GROWN && isDeadOrDying() && !level().isClientSide) {
            for (int side = -1; side <= 1; side += 2) {
                if (!(getType().create(level()) instanceof SulfurCube small)) continue;
                if (hasCustomName()) small.setCustomName(getCustomName());
                if (isPersistenceRequired()) small.setPersistenceRequired();
                small.setSize(SMALL, true);
                small.moveTo(getX() + side * 0.25, getY() + 0.3, getZ() + side * 0.25, this.random.nextFloat() * 360.0F, 0.0F);
                level().addFreshEntity(small);
            }
            super.setSize(SMALL, false); // a slime would fall into two to four by itself
        }
        super.remove(reason);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            rollOn();
            return;
        }
        if (!isAlive()) return;
        if (getSize() < GROWN && ++this.age >= GROW_UP) {
            this.age = 0;
            setSize(GROWN, true);
        }
        if (isBall()) ballTick(Kind.of(block().get()));
    }

    private void ballTick(Kind kind) {
        if (kind == Kind.EXPLOSIVE) {
            if (fuse() == 0 && isOnFire()) light();
            if (fuse() > 0) {
                this.entityData.set(FUSE, fuse() - 1);
                if (fuse() == 0) {
                    discard();
                    level().explode(this, getX(), getY(0.5), getZ(), 3.0F, Level.ExplosionInteraction.TNT);
                }
            }
        } else if (kind == Kind.HOT && this.tickCount % 10 == 0) {
            for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.1), e -> e != this && e.isAlive() && !e.fireImmune())) {
                e.hurt(damageSources().hotFloor(), 1.0F);
            }
        } else if (kind == Kind.COLD && net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(level(), this)) {
            BlockPos at = blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 0, 1))) {
                if (level().getBlockState(p).is(Blocks.WATER) && level().getFluidState(p).isSource() && level().getBlockState(p.above()).isAir()) {
                    level().setBlockAndUpdate(p, Blocks.FROSTED_ICE.defaultBlockState());
                    level().scheduleTick(p.immutable(), Blocks.FROSTED_ICE, 60 + this.random.nextInt(60));
                }
            }
        }
    }

    private void light() {
        this.entityData.set(FUSE, FUSE_TIME);
        level().playSound(null, this, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    // ---- the ball

    @Override
    protected boolean isImmobile() {
        return isBall() || super.isImmobile();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!isBall() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || !isAlive()) return false;
        Kind kind = Kind.of(block().get());
        if (kind == Kind.EXPLOSIVE && fuse() == 0 && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION))) light();
        Entity by = source.getDirectEntity();
        if (by == null || source.is(DamageTypeTags.IS_EXPLOSION)) return false; // an explosion throws it by itself
        Vec3 way = by instanceof LivingEntity ? by.getLookAngle() : by.getDeltaMovement();
        Vec3 flat = new Vec3(way.x, 0, way.z);
        flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(getX() - by.getX(), 0, getZ() - by.getZ()) : flat;
        double strength = (0.3 + Math.min(amount, 12.0F) * 0.02 + (by.isSprinting() ? 0.15 : 0.0)) * (1.0 - kind.resistance);
        double up = kind == Kind.SLOW_FLAT || kind == Kind.FAST_FLAT ? 0.12 : 0.24 + Math.max(0.0, way.y) * 0.4;
        setDeltaMovement(getDeltaMovement().scale(0.4).add(flat.normalize().scale(strength)).add(0, up + strength * 0.12, 0));
        setOnGround(false);
        this.hasImpulse = true;
        this.hurtMarked = true;
        this.targetSquish = -0.4F;
        playSound(SoundEvents.SLIME_ATTACK, 1.0F, 0.8F + this.random.nextFloat() * 0.3F);
        return false;
    }

    /** Flies, bounces and rolls instead of walking. */
    @Override
    public void travel(Vec3 input) {
        if (!isBall()) {
            super.travel(input);
            return;
        }
        if (!isControlledByLocalInstance()) return;
        Kind kind = Kind.of(block().get());
        Vec3 v = getDeltaMovement();
        move(MoverType.SELF, v);
        Vec3 after = getDeltaMovement();
        double x = Math.abs(after.x - v.x) > 1.0E-6 && this.horizontalCollision ? -v.x * kind.bounce : after.x;
        double z = Math.abs(after.z - v.z) > 1.0E-6 && this.horizontalCollision ? -v.z * kind.bounce : after.z;
        double y = v.y;
        if (this.verticalCollision) {
            y = Math.abs(v.y) > 0.16 ? -v.y * kind.bounce : 0.0;
            if (Math.abs(y) < 0.1) y = 0.0;
        }
        double air = 0.98 - 0.1 * kind.drag;
        if (isInWater() || isInLava()) {
            y = (kind.floats ? y + 0.05 : y - 0.02) * 0.85;
            air = 0.88;
        } else if (!isNoGravity()) {
            y = (y - 0.08) * 0.98;
        }
        if (onGround()) air *= Math.max(0.2, 1.0 - 0.3 * kind.friction);
        setDeltaMovement(x * air, y, z * air);
        calculateEntityAnimation(false);
    }

    /** Turns the ball with the way it went; at rest it comes to lie on the nearest of its sides. */
    private void rollOn() {
        this.rollBefore.set(this.roll);
        if (!isBall()) {
            this.roll.identity();
            return;
        }
        float dx = (float) (getX() - this.xo), dz = (float) (getZ() - this.zo), way = (float) Math.sqrt(dx * dx + dz * dz);
        if (way > 0.015F) {
            this.roll.premul(new Quaternionf().rotationAxis(Math.min(way / (getBbWidth() * 0.62F), 1.2F), dz / way, 0F, -dx / way)).normalize();
        } else {
            Matrix3f m = this.roll.get(new Matrix3f());
            Vector3f right = side(m.getColumn(0, new Vector3f())), up = m.getColumn(1, new Vector3f());
            up.sub(new Vector3f(right).mul(right.dot(up)));
            up = side(up);
            Vector3f back = new Vector3f(right).cross(up);
            this.roll.slerp(new Quaternionf().setFromNormalized(new Matrix3f(right, up, back)), 0.3F);
        }
    }

    /** the axis a vector points along most */
    private static Vector3f side(Vector3f v) {
        Direction d = Direction.getNearest(v.x, v.y, v.z);
        return new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    public Quaternionf roll(float partialTicks) {
        return new Quaternionf(this.rollBefore).slerp(this.roll, partialTicks);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    // ---- a peaceful slime

    @Override
    protected boolean isDealsDamage() {
        return false;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    protected ResourceLocation getDefaultLootTable() {
        return getType().getDefaultLootTable();
    }

    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        giveBack();
    }

    @Override
    protected ParticleOptions getParticleType() {
        return new BlockParticleOption(ParticleTypes.BLOCK, TerraSulfurBlocks.SULFUR.raw().get().defaultBlockState());
    }

    // ---- saving

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Age", this.age);
        tag.putInt("Fuse", fuse());
        block().ifPresent(b -> tag.put("Block", NbtUtils.writeBlockState(b)));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setHealth(tag.contains("Health") ? tag.getFloat("Health") : getMaxHealth()); // the size came after the health and set its limit
        this.age = tag.getInt("Age");
        setBlock(tag.contains("Block") ? Optional.of(NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), tag.getCompound("Block"))).filter(b -> !b.isAir()) : Optional.empty());
        this.entityData.set(FUSE, tag.getInt("Fuse"));
    }
}
