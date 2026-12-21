package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Config;

import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.api.systems.OxygenApi;
import earth.terrarium.adastra.common.blocks.LaunchPadBlock;
import earth.terrarium.adastra.common.config.AdAstraConfig;
import earth.terrarium.adastra.common.tags.ModFluidTags;
import earth.terrarium.botarium.common.fluid.FluidApi;
import earth.terrarium.botarium.common.fluid.FluidConstants;
import earth.terrarium.botarium.common.fluid.base.FluidContainer;
import earth.terrarium.botarium.common.fluid.impl.SimpleFluidContainer;
import earth.terrarium.botarium.common.item.ItemStackHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.NotNull;

/**
 * The Cargo Rocket: a rocket without a seat. It takes its cargo through the Cargo Loader beside its launch pad (or by
 * hand), carries more fuel than a crewed rocket and flies by itself from launch pad to launch pad.
 * <p>
 * It is its own entity, not a subclass of Ad Astra's {@code Rocket}: javac refuses to compile any subclass of Ad Astra's
 * {@code Vehicle} on Forge (its {@code getParts()} clashes with Forge's). The launch pad logic, the countdown, the flight
 * and the particles follow Ad Astra's {@code Rocket} and {@code Vehicle} (Ad Astra is MIT licensed, Copyright (c) Terrarium);
 * the launch pad, the fuels, the model, the flame and the sounds are Ad Astra's own.
 */
public class CargoRocket extends Entity implements FuelHelper.HasFuelTank {

    /** The slots of cargo, six rows of nine. */
    public static final int CARGO_SLOTS = 54;
    public static final int COUNTDOWN_LENGTH = 20 * 10; // 10 seconds, like Ad Astra's rockets
    private static final float ACCELERATION = 0.005F * AdAstraLogistics.SCALE;
    private static final float MAX_SPEED = 1.0F * AdAstraLogistics.SCALE;
    /** The five engines of the model (a middle one and four around it), in model units from the middle of the base; the model is 16.4 tall. */
    private static final double[][] ENGINES = {{0, 0}, {0.55, 0.55}, {-0.55, 0.55}, {0.55, -0.55}, {-0.55, -0.55}};
    private static final double MODEL_TO_WORLD = 4.8 * AdAstraLogistics.SCALE / 16.4;

    public static final EntityDataAccessor<Boolean> IS_LAUNCHING = SynchedEntityData.defineId(CargoRocket.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Integer> LAUNCH_TICKS = SynchedEntityData.defineId(CargoRocket.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Boolean> HAS_LAUNCHED = SynchedEntityData.defineId(CargoRocket.class, EntityDataSerializers.BOOLEAN);
    /** Coming down onto its destination pad (see {@link #arriveAbove}). */
    public static final EntityDataAccessor<Boolean> DESCENDING = SynchedEntityData.defineId(CargoRocket.class, EntityDataSerializers.BOOLEAN);

    private final TagKey<Fluid> fuelTag;
    private final SimpleFluidContainer tank;
    private final Cargo cargo = new Cargo();

    private boolean launchpadBound;
    /** Client only: the landing burn's sound has been started for this descent. */
    private boolean startedLandingSound;
    /** Where it flies to, with the fuel the flight takes (millibuckets): set by the loader that launches it. */
    @Nullable
    private GlobalPos target;
    private int missionCost;
    /** The pad it is landing on, while it descends. */
    @Nullable
    private BlockPos landingPad;
    /** Arrived with cargo that the loader of this pad is to unload (see {@link CargoLoaderBlockEntity}). */
    private boolean deliveryPending;
    private float speed = 0.05F;
    public boolean startedRocketSound;

    // smooth movement on the client
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot;

    public CargoRocket(EntityType<?> type, Level level) {
        super(type, level);
        this.fuelTag = tagForTier(AF9Config.CARGO_ROCKET_TIER.get());
        TagKey<Fluid> tag = fuelTag;
        this.tank = new SimpleFluidContainer(FluidConstants.fromMillibuckets(AF9Config.CARGO_ROCKET_FUEL.get()), 1,
                (amount, fluid) -> fluid.is(tag));
    }

    /** The fuel of the tier of Ad Astra's rockets that the config says the Cargo Rocket is. */
    public static TagKey<Fluid> tagForTier(int tier) {
        return switch (tier) {
            case 1 -> ModFluidTags.TIER_1_ROCKET_FUEL;
            case 3 -> ModFluidTags.TIER_3_ROCKET_FUEL;
            case 4 -> ModFluidTags.TIER_4_ROCKET_FUEL;
            default -> ModFluidTags.TIER_2_ROCKET_FUEL;
        };
    }

    public int tier() {
        return AF9Config.CARGO_ROCKET_TIER.get();
    }

    // ---- data ----

    @Override
    protected void defineSynchedData() {
        entityData.define(IS_LAUNCHING, false);
        entityData.define(LAUNCH_TICKS, -1);
        entityData.define(HAS_LAUNCHED, false);
        entityData.define(DESCENDING, false);
    }

    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {
        cargo.fromTag(tag.getList("Cargo", Tag.TAG_COMPOUND));
        entityData.set(IS_LAUNCHING, tag.getBoolean("Launching"));
        entityData.set(LAUNCH_TICKS, tag.contains("LaunchTicks") ? tag.getInt("LaunchTicks") : -1);
        entityData.set(HAS_LAUNCHED, tag.getBoolean("HasLaunched"));
        speed = tag.contains("Speed") ? tag.getFloat("Speed") : 0.05F;
        launchpadBound = tag.getBoolean("PadBound");
        tank.deserialize(tag);
        missionCost = tag.getInt("MissionCost");
        target = tag.contains("TargetDimension") ? GlobalPos.of(
                ResourceKey.create(Registries.DIMENSION, new ResourceLocation(tag.getString("TargetDimension"))),
                BlockPos.of(tag.getLong("TargetPos"))) : null;
        landingPad = tag.contains("LandingPad") ? BlockPos.of(tag.getLong("LandingPad")) : null;
        entityData.set(DESCENDING, tag.getBoolean("Descending"));
        deliveryPending = tag.getBoolean("DeliveryPending");
    }

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {
        tag.put("Cargo", cargo.toTag());
        tag.putBoolean("Launching", isLaunching());
        tag.putInt("LaunchTicks", launchTicks());
        tag.putBoolean("HasLaunched", hasLaunched());
        tag.putFloat("Speed", speed);
        tag.putBoolean("PadBound", launchpadBound);
        tank.serialize(tag);
        tag.putInt("MissionCost", missionCost);
        if (target != null) {
            tag.putString("TargetDimension", target.dimension().location().toString());
            tag.putLong("TargetPos", target.pos().asLong());
        }
        if (landingPad != null) tag.putLong("LandingPad", landingPad.asLong());
        tag.putBoolean("Descending", isDescending());
        tag.putBoolean("DeliveryPending", deliveryPending);
    }

    /** The cargo hold: a container that keeps its slots in order and is only valid close to the rocket. */
    public final class Cargo extends SimpleContainer {

        Cargo() {
            super(CARGO_SLOTS);
        }

        @Override
        public boolean stillValid(@NotNull Player player) {
            // the distance to the box, not to the rocket's feet: the rocket is 19 blocks tall, and a player clicking its upper
            // part is far from its feet (the screen closed at once)
            var box = getBoundingBox();
            var eye = player.getEyePosition();
            double dx = Math.max(Math.max(box.minX - eye.x, 0.0), eye.x - box.maxX);
            double dy = Math.max(Math.max(box.minY - eye.y, 0.0), eye.y - box.maxY);
            double dz = Math.max(Math.max(box.minZ - eye.z, 0.0), eye.z - box.maxZ);
            return !isRemoved() && dx * dx + dy * dy + dz * dz < 64.0;
        }

        @Override
        public void fromTag(@NotNull ListTag list) {
            for (int i = 0; i < list.size() && i < getContainerSize(); i++) setItem(i, ItemStack.of(list.getCompound(i)));
        }

        @NotNull
        @Override
        public ListTag createTag() {
            return toTag();
        }

        ListTag toTag() {
            ListTag list = new ListTag();
            for (int i = 0; i < getContainerSize(); i++) list.add(getItem(i).save(new CompoundTag()));
            return list;
        }
    }

    public Container cargo() {
        return cargo;
    }

    // ---- fuel (FuelHelper.HasFuelTank: the loaders fill it) ----

    @Override
    public FluidContainer fuelContainer() {
        return tank;
    }

    @Override
    public TagKey<Fluid> fuelTag() {
        return fuelTag;
    }

    /** Whether the fuel in the tank is one of Ad Astra's efficient fuels (a third of the fuel per flight). */
    public boolean efficientFuel() {
        var fluid = tank.getFirstFluid();
        return !fluid.isEmpty() && fluid.getFluid().is(earth.terrarium.adastra.common.tags.ModFluidTags.EFFICIENT_FUEL);
    }

    /** The millibuckets of fuel in the tank. */
    public int fuelAmount() {
        return (int) FluidConstants.toMillibuckets(tank.getFirstFluid().getFluidAmount());
    }

    public int fuelCapacity() {
        return (int) FluidConstants.toMillibuckets(tank.getTankCapacity(0));
    }

    /** Takes {@code millibuckets} of fuel out of the tank (when {@code simulate} is false); false when there is less. */
    public boolean consumeFuel(int millibuckets, boolean simulate) {
        if (level().isClientSide()) return false;
        if (millibuckets <= 0) return true;
        var fluid = tank.getFirstFluid();
        if (fluid.isEmpty()) return false;
        long units = FluidConstants.fromMillibuckets(millibuckets);
        return tank.extractFluid(fluid.copyWithAmount(units), simulate).getFluidAmount() >= units;
    }

    // ---- cargo ----

    /**
     * Puts the stack into the cargo hold (merging with what is there first).
     * @return what did not fit
     */
    public ItemStack insertCargo(ItemStack stack) {
        ItemStack rest = stack.copy();
        for (int pass = 0; pass < 2 && !rest.isEmpty(); pass++) {
            for (int slot = 0; slot < CARGO_SLOTS && !rest.isEmpty(); slot++) {
                ItemStack there = cargo.getItem(slot);
                if (pass == 0) {
                    if (there.isEmpty() || !ItemStack.isSameItemSameTags(there, rest)) continue;
                    int room = Math.min(there.getMaxStackSize(), cargo.getMaxStackSize()) - there.getCount();
                    int moved = Math.min(room, rest.getCount());
                    if (moved <= 0) continue;
                    there.grow(moved);
                    rest.shrink(moved);
                } else if (there.isEmpty()) {
                    cargo.setItem(slot, rest.split(Math.min(rest.getMaxStackSize(), rest.getCount())));
                }
            }
        }
        cargo.setChanged();
        return rest;
    }

    // ---- state ----

    public boolean isLaunching() {
        return entityData.get(IS_LAUNCHING);
    }

    public int launchTicks() {
        return entityData.get(LAUNCH_TICKS);
    }

    public boolean hasLaunched() {
        return entityData.get(HAS_LAUNCHED);
    }

    public boolean isDescending() {
        return entityData.get(DESCENDING);
    }

    /** Whether the rocket is at rest on its pad (not counting down, not flying, not landing): the loaders only load then. */
    public boolean isIdle() {
        return !isLaunching() && !hasLaunched() && !isDescending();
    }

    public boolean isDeliveryPending() {
        return deliveryPending;
    }

    public void setDeliveryPending(boolean pending) {
        this.deliveryPending = pending;
    }

    /** Whether every slot of the hold holds a full stack. */
    public boolean cargoFull() {
        for (int i = 0; i < cargo.getContainerSize(); i++) {
            ItemStack stack = cargo.getItem(i);
            if (stack.isEmpty() || stack.getCount() < Math.min(stack.getMaxStackSize(), cargo.getMaxStackSize())) return false;
        }
        return true;
    }

    /** Whether any slot of the hold has something in it. */
    public boolean hasCargo() {
        return !cargo.isEmpty();
    }

    // ---- interaction ----

    @Override
    public boolean canCollideWith(@NotNull Entity entity) {
        return Boat.canVehicleCollide(this, entity);
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        // like Ad Astra's rockets: not while the countdown runs or in flight, and only a player breaks it
        if (!isIdle()) return false;
        if (isInvulnerableTo(source) || source.is(DamageTypeTags.IS_PROJECTILE)) return false;
        if (amount >= 0 && source.getEntity() instanceof Player player) {
            playSound(SoundEvents.NETHERITE_BLOCK_BREAK);
            if (!player.getAbilities().instabuild) drop();
            discard();
            return true;
        }
        return false;
    }

    /** The rocket as an item (with its fuel) and what is in the hold. */
    public void drop() {
        Containers.dropItemStack(level(), getX(), getY(), getZ(), getDropStack());
        Containers.dropContents(level(), blockPosition(), cargo);
    }

    public ItemStack getDropStack() {
        ItemStackHolder stack = new ItemStackHolder(AdAstraLogistics.CARGO_ROCKET_ITEM.get().getDefaultInstance());
        FluidContainer container = FluidContainer.of(stack);
        if (container != null) FluidApi.moveFluid(tank, container, tank.getFirstFluid(), false);
        return stack.getStack();
    }

    @NotNull
    @Override
    public InteractionResult interact(@NotNull Player player, @NotNull InteractionHand hand) {
        if (!level().isClientSide()) openCargo(player);
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    /** The hold as a chest screen. */
    public void openCargo(Player player) {
        if (level().isClientSide()) return;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) return;
        net.minecraftforge.network.NetworkHooks.openScreen(serverPlayer,
                new SimpleMenuProvider((id, inventory, p) -> new CargoRocketMenu(id, inventory, cargo, CargoRocketMenu.dataOf(this)),
                        Component.translatable("entity.af9.cargo_rocket")), buffer -> buffer.writeVarInt(getId()));
    }

    // ---- movement (Ad Astra's Vehicle) ----

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpYRot = yRot;
        lerpXRot = xRot;
        lerpSteps = steps;
    }

    private void tickLerp() {
        if (isControlledByLocalInstance()) {
            lerpSteps = 0;
            syncPacketPositionCodec(getX(), getY(), getZ());
        }
        if (lerpSteps > 0) {
            double x = getX() + (lerpX - getX()) / lerpSteps;
            double y = getY() + (lerpY - getY()) / lerpSteps;
            double z = getZ() + (lerpZ - getZ()) / lerpSteps;
            double g = Mth.wrapDegrees(lerpYRot - getYRot());
            setYRot(getYRot() + (float) g / lerpSteps);
            setXRot(getXRot() + (float) (lerpXRot - getXRot()) / lerpSteps);
            lerpSteps--;
            setPos(x, y, z);
            setRot(getYRot(), getXRot());
        }
    }

    private void tickGravity() {
        Vec3 velocity = getDeltaMovement();
        double gravity = 0.05 * GravityApi.API.getGravity(this);
        setDeltaMovement(velocity.x, velocity.y - gravity, velocity.z);
    }

    private void tickFriction() {
        float friction = level().getBlockState(getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction();
        float factor = onGround() ? friction * 0.91F : 0.91F;
        Vec3 delta = getDeltaMovement();
        setDeltaMovement(delta.x * factor, delta.y, delta.z * factor);
    }

    @Override
    public void tick() {
        super.tick();
        tickLerp();
        if (isDescending()) {
            descentTick();
        } else if (!isNoGravity()) {
            tickGravity();
        }
        setPos(getX(), getY(), getZ());
        if (isControlledByLocalInstance()) {
            move(MoverType.SELF, getDeltaMovement());
            tickFriction();
        }
        if (isDescending()) {
            afterDescentMove();
            return;
        }
        launchPadTick();
        if (isLaunching()) {
            entityData.set(LAUNCH_TICKS, launchTicks() - 1);
            if (launchTicks() <= 0) launch();
            spawnSmokeParticles();
        } else if (hasLaunched()) {
            flightTick();
        }
    }

    /** The rocket belongs to its launch pad: without one under it (it was broken) it drops itself; a redstone signal launches it. */
    private void launchPadTick() {
        if (level().isClientSide() || tickCount % 5 != 0) return;
        if (isLaunching() || hasLaunched()) return;
        var state = level().getBlockState(blockPosition());
        if (!state.hasProperty(LaunchPadBlock.PART)) {
            if (launchpadBound) {
                drop();
                playSound(SoundEvents.NETHERITE_BLOCK_BREAK);
                discard();
            }
        } else {
            launchpadBound = true;
            if (state.getValue(LaunchPadBlock.POWERED) && hasEnoughFuel()) initiateLaunchSequence();
        }
    }

    private void flightTick() {
        if (!level().isClientSide() && getY() >= AdAstraConfig.atmosphereLeave) {
            leaveAtmosphere();
            return;
        }
        // Ad Astra's ramp (0.005 per tick up to 1 block a tick), times the rocket's size: it is four times as big, and at
        // the normal numbers it would look four times as slow
        if (speed < MAX_SPEED) speed = Math.min(MAX_SPEED, speed + ACCELERATION);
        Vec3 delta = getDeltaMovement();
        setDeltaMovement(delta.x(), speed, delta.z());
        if (level().isClientSide() && !startedRocketSound) {
            startedRocketSound = true;
            com.af9.core.compat.adastra.logistics.client.CargoRocketSound.play(this);
        }
        spawnRocketParticles();
        burnEntitiesUnderRocket();
    }

    /** Above the atmosphere: on its way to the destination pad, or (no destination) lost. */
    protected void leaveAtmosphere() {
        if (target == null) {
            explode();
            return;
        }
        GlobalPos destination = target;
        target = null;
        deliveryPending = true;
        CargoFlights.depart(this, destination);
    }

    // ---- the flight's end: coming down on the destination pad ----

    /** Called when the rocket arrives (by {@link CargoFlights}): put it high above the pad, coming down. */
    public void arriveAbove(ServerLevel destination, BlockPos pad, int y) {
        setLevel(destination);
        landingPad = pad;
        setPos(pad.getX() + 0.5, y, pad.getZ() + 0.5);
        setYRot(getYRot());
        setDeltaMovement(0, -0.5, 0);
        entityData.set(HAS_LAUNCHED, false);
        entityData.set(IS_LAUNCHING, false);
        entityData.set(LAUNCH_TICKS, -1);
        entityData.set(DESCENDING, true);
        launchpadBound = false;
        speed = 0.05F;
    }

    /** The top of the pad's slab, where the rocket's feet are when it stands on it. */
    private static double padTop(BlockPos pad) {
        return pad.getY() + 0.125;
    }

    private void descentTick() {
        if (level().isClientSide()) {
            spawnRocketParticles();
            if (!startedLandingSound) {
                startedLandingSound = true;
                com.af9.core.compat.adastra.logistics.client.CargoRocketSound.playLanding(this);
            }
            return;
        }
        BlockPos pad = landingPad == null ? blockPosition() : landingPad;
        if (level() instanceof ServerLevel server && tickCount % 20 == 0) {
            // keep the landing site loaded while the rocket comes down
            server.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(pad), 3, pad);
        }
        double height = getY() - padTop(pad);
        // slow down towards the pad; wait above it while another rocket stands there
        boolean occupied = !level().getEntitiesOfClass(CargoRocket.class, LaunchPads.above(pad), other -> other != this && !other.isDescending()).isEmpty();
        double hold = occupied ? 4.8 * AdAstraLogistics.SCALE + 2 : 0.0;
        // fast from high up (3 blocks a tick), then slowing in proportion to the height left: about four seconds from 120 blocks
        double wanted = height > hold + 0.2 ? -Mth.clamp((height - hold) * 0.08, 0.25, 3.0) : 0.0;
        setDeltaMovement(0, wanted, 0);
    }

    private void afterDescentMove() {
        if (level().isClientSide() || landingPad == null) return;
        double top = padTop(landingPad);
        boolean padThere = LaunchPads.isPad(level(), landingPad);
        // landed: on the pad, or within a quarter block of it. (The descent stops pushing down at 0.2 blocks, so a rocket that
        // stopped between 0.02 and 0.2 above the pad hovered there for ever with its descent never ending: "rocket is busy".)
        if (getY() <= top + 0.25 || (onGround() && getY() < top + 3)) {
            if (padThere) setPos(landingPad.getX() + 0.5, top, landingPad.getZ() + 0.5);
            setDeltaMovement(Vec3.ZERO);
            entityData.set(DESCENDING, false);
            startedLandingSound = false;
            launchpadBound = padThere;
            landingPad = null;
            level().playSound(null, blockPosition(), SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS, 2, 0.8F);
        }
    }

    // ---- launching ----

    /** Fuel for the flight now planned, in millibuckets. */
    protected int fuelCost() {
        return missionCost;
    }

    /** The destination this rocket is to fly to when it launches, or null. */
    @Nullable
    public GlobalPos target() {
        return target;
    }

    /** Sets the flight (the loader checked it with {@link CargoRoute}) and starts the countdown. */
    public boolean startMission(GlobalPos destination, int cost) {
        if (!isIdle()) return false;
        this.target = destination;
        this.missionCost = cost;
        initiateLaunchSequence();
        if (!isLaunching()) {
            // the fuel was not there after all
            this.target = null;
            this.missionCost = 0;
            return false;
        }
        deliveryPending = false;
        return true;
    }

    public boolean hasEnoughFuel() {
        return canStartFlight() && consumeFuel(fuelCost(), true);
    }

    /** Whether the rocket may lift off now: it has somewhere to go. */
    protected boolean canStartFlight() {
        return target != null;
    }

    public void initiateLaunchSequence() {
        if (!isIdle() || !canStartFlight() || !consumeFuel(fuelCost(), true)) return;
        entityData.set(IS_LAUNCHING, true);
        entityData.set(LAUNCH_TICKS, COUNTDOWN_LENGTH);
        level().playSound(null, blockPosition(), AdAstraSounds.launch(), SoundSource.AMBIENT, 10, 1);
        consumeFuel(fuelCost(), false);
    }

    private void launch() {
        // lifted off: the pad it stood on is free again (the destination stays reserved)
        if (!level().isClientSide() && getServer() != null) CargoFlights.release(getServer(), getUUID(), target == null ? null : target);
        entityData.set(HAS_LAUNCHED, true);
        entityData.set(IS_LAUNCHING, false);
        entityData.set(LAUNCH_TICKS, -1);
    }

    // ---- effects (Ad Astra's Rocket) ----

    private void spawnSmokeParticles() {
        if (!level().isClientSide()) return;
        for (int i = 0; i < 6; i++) {
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY(), getZ(),
                    Mth.nextDouble(level().random, -0.05, 0.05), Mth.nextDouble(level().random, -0.05, 0.05),
                    Mth.nextDouble(level().random, -0.05, 0.05));
        }
    }

    private void spawnRocketParticles() {
        if (!level().isClientSide()) return;
        // one exhaust for each of the five engines, turned with the rocket (the renderer turns the model by 180 - yaw)
        double angle = Math.toRadians(180.0 - getYRot());
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (double[] engine : ENGINES) {
            double x = getX() + (engine[0] * cos + engine[1] * sin) * MODEL_TO_WORLD;
            double z = getZ() + (-engine[0] * sin + engine[1] * cos) * MODEL_TO_WORLD;
            for (int i = 0; i < 5; i++) {
                level().addParticle(AdAstraSounds.flame(), x, getY() - 0.2, z,
                        Mth.nextDouble(level().random, -0.05, 0.05), Mth.nextDouble(level().random, -0.3, -0.05),
                        Mth.nextDouble(level().random, -0.05, 0.05));
            }
            for (int i = 0; i < 2; i++) {
                level().addParticle(AdAstraSounds.smoke(), x, getY() - 0.2, z,
                        Mth.nextDouble(level().random, -0.05, 0.05), Mth.nextDouble(level().random, -0.2, -0.02),
                        Mth.nextDouble(level().random, -0.05, 0.05));
            }
        }
    }

    private void burnEntitiesUnderRocket() {
        if (level().isClientSide()) return;
        for (LivingEntity entity : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(2, 30, 2).move(0, -37, 0))) {
            entity.setSecondsOnFire(10);
            entity.hurt(damageSources().inFire(), 10);
        }
    }

    /** Set when the rocket is taken out of the level on its way to a pad: its reservation of that pad stays. */
    boolean departing;

    @Override
    public void remove(@NotNull RemovalReason reason) {
        // gone for good (broken, picked up, blown up, killed): its pads are free
        if (!departing && !level().isClientSide() && reason.shouldDestroy() && getServer() != null) {
            CargoFlights.release(getServer(), getUUID(), null);
        }
        super.remove(reason);
    }

    public void explode() {
        if (level().isClientSide()) return;
        level().explode(this, getX(), getY(), getZ(), 7 + tier() * 2, OxygenApi.API.hasOxygen(level()), Level.ExplosionInteraction.TNT);
        discard();
    }

    /** The block the rocket stands on (the launch pad), for the loaders. */
    public BlockPos padPos() {
        return blockPosition();
    }
}
