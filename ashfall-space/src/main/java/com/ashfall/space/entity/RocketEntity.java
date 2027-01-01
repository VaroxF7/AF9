package com.ashfall.space.entity;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.fluids.FluidStack;

import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.menu.RocketMenu;
import com.ashfall.space.net.OpenPlanetMapPayload;
import com.ashfall.space.planet.Planet;

/**
 * A rocket with one seat. The server flies it: countdown, climb, a stop in orbit where the pilot picks a planet, and a powered landing.
 * It stands wherever it landed and can lift off from there again.
 */
public class RocketEntity extends VehicleEntity {
    public enum Phase { IDLE, COUNTDOWN, ASCENT, ORBIT, DESCENT }

    public static final int TANK = 3000;
    public static final int LIFT_OFF_FUEL = 1000;
    public static final int CARGO = 9;
    public static final int COUNTDOWN = 200;
    /** Blocks above the top of the world at which the pilot gets the planet map. */
    public static final int ORBIT_ABOVE_TOP = 200;
    private static final int ARRIVE_ABOVE_TOP = 60;
    private static final int TIER = 1;
    private static final double ACCELERATION = 0.012;
    private static final double TOP_SPEED = 2.6;
    private static final double STEER = 0.22;
    /** Jump has to be held this long, so that nobody lifts off by accident. */
    private static final int HOLD_TO_LAUNCH = 15;

    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(RocketEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TIMER = SynchedEntityData.defineId(RocketEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FUEL = SynchedEntityData.defineId(RocketEntity.class, EntityDataSerializers.INT);

    private final SimpleContainer cargo = new SimpleContainer(CARGO);
    private final FluidStacksResourceHandler tank = new FluidStacksResourceHandler(1, TANK) {
        @Override
        public boolean isValid(int index, FluidResource resource) {
            return resource.is(SpaceRegistry.ROCKET_FUELS);
        }

        @Override
        protected void onContentsChanged(int index, FluidStack previous) {
            RocketEntity.this.entityData.set(FUEL, (int) this.getAmountAsLong(0));
        }
    };
    private int jumpHeld;

    public RocketEntity(EntityType<? extends RocketEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    // ---- state ----

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PHASE, 0);
        builder.define(TIMER, 0);
        builder.define(FUEL, 0);
    }

    public Phase phase() {
        return Phase.values()[Math.clamp(this.entityData.get(PHASE), 0, Phase.values().length - 1)];
    }

    private void setPhase(Phase phase) {
        this.entityData.set(PHASE, phase.ordinal());
        this.entityData.set(TIMER, 0);
    }

    /** Ticks since the phase began. */
    public int timer() {
        return this.entityData.get(TIMER);
    }

    public int fuel() {
        return this.entityData.get(FUEL);
    }

    public int tier() {
        return TIER;
    }

    public SimpleContainer cargo() {
        return this.cargo;
    }

    public FluidStacksResourceHandler tank() {
        return this.tank;
    }

    public double orbitHeight() {
        return this.level().getMaxY() + ORBIT_ABOVE_TOP;
    }

    public boolean isFlying() {
        return this.phase() == Phase.ASCENT || this.phase() == Phase.ORBIT || this.phase() == Phase.DESCENT;
    }

    public boolean enginesOn() {
        Phase phase = this.phase();
        return phase == Phase.ASCENT || phase == Phase.DESCENT || phase == Phase.COUNTDOWN && this.timer() > COUNTDOWN - 50;
    }

    /** Takes fuel out of the tank; false, and nothing taken, when there is not enough. */
    private boolean burn(int amount) {
        int fuel = (int) this.tank.getAmountAsLong(0);
        if (fuel < amount) {
            return false;
        }
        this.tank.set(0, fuel == amount ? FluidResource.EMPTY : this.tank.getResource(0), fuel - amount);
        this.entityData.set(FUEL, fuel - amount);
        return true;
    }

    // ---- flight ----

    @Override
    public void tick() {
        super.tick();
        if (this.getHurtTime() > 0) {
            this.setHurtTime(this.getHurtTime() - 1);
        }
        if (this.getDamage() > 0) {
            this.setDamage(this.getDamage() - 1);
        }
        if (this.level() instanceof ServerLevel level) {
            this.entityData.set(TIMER, this.timer() + 1);
            switch (this.phase()) {
                case IDLE -> this.tickIdle(level);
                case COUNTDOWN -> this.tickCountdown(level);
                case ASCENT -> this.tickAscent(level);
                case ORBIT -> this.tickOrbit();
                case DESCENT -> this.tickDescent(level);
            }
        } else {
            this.getInterpolation().interpolate();
            if (this.enginesOn()) {
                this.spawnExhaust();
            }
        }
    }

    private @Nullable ServerPlayer pilot() {
        return this.getFirstPassenger() instanceof ServerPlayer player ? player : null;
    }

    private void tickIdle(ServerLevel level) {
        double fall = Math.max(-1.5, this.getDeltaMovement().y - 0.04);
        if (level.getFluidState(BlockPos.containing(this.getX(), this.getY() + 1, this.getZ())).isSource()) {
            fall = 0.06;                                                      // floats, one block deep
        } else if (!level.getFluidState(BlockPos.containing(this.getX(), this.getY() + 0.5, this.getZ())).isEmpty()) {
            fall = 0;
        }
        this.setDeltaMovement(0, fall, 0);
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (this.onGround()) {
            this.setDeltaMovement(Vec3.ZERO);
        }
        ServerPlayer pilot = this.pilot();
        this.jumpHeld = pilot != null && pilot.getLastClientInput().jump() ? this.jumpHeld + 1 : 0;
        if (this.jumpHeld == HOLD_TO_LAUNCH) {
            this.tryLaunch(level, pilot);
        }
    }

    private void tryLaunch(ServerLevel level, ServerPlayer pilot) {
        if (Planet.of(level) == null) {
            pilot.sendOverlayMessage(Component.translatable("message.ashfall_space.no_launch_here"));
        } else if (this.fuel() < LIFT_OFF_FUEL) {
            pilot.sendOverlayMessage(Component.translatable("message.ashfall_space.no_fuel", LIFT_OFF_FUEL));
        } else if (this.skyBlocked(level)) {
            pilot.sendOverlayMessage(Component.translatable("message.ashfall_space.sky_blocked"));
        } else {
            this.setPhase(Phase.COUNTDOWN);
        }
    }

    private boolean skyBlocked(ServerLevel level) {
        int top = Mth.floor(this.getBoundingBox().maxY);
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(this.getBoundingBox().minX), 0, Mth.floor(this.getBoundingBox().minZ),
                Mth.floor(this.getBoundingBox().maxX), 0, Mth.floor(this.getBoundingBox().maxZ))) {
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > top) {
                return true;
            }
        }
        return false;
    }

    private void tickCountdown(ServerLevel level) {
        int left = COUNTDOWN - this.timer();
        if (this.pilot() == null) {                                           // the pilot got out: called off
            this.setPhase(Phase.IDLE);
            return;
        }
        if (left > 0 && left % 20 == 0) {
            level.playSound(null, this, SpaceRegistry.COUNTDOWN_BEEP.get(), SoundSource.NEUTRAL, 1F, left <= 60 ? 1.3F : 1F);
        }
        if (left == 50) {
            level.playSound(null, this, SpaceRegistry.ROCKET_IGNITION.get(), SoundSource.NEUTRAL, 4F, 1F);
        }
        if (left <= 0) {
            this.setPhase(this.burn(LIFT_OFF_FUEL) ? Phase.ASCENT : Phase.IDLE);
        }
    }

    private void tickAscent(ServerLevel level) {
        double speed = Math.min(TOP_SPEED, this.getDeltaMovement().y + ACCELERATION);
        this.setDeltaMovement(0, speed, 0);
        this.move(MoverType.SELF, this.getDeltaMovement());
        this.scorch(level);
        if (this.verticalCollision && !this.onGround() && this.timer() > 5) {  // something was built over it meanwhile
            this.setPhase(Phase.DESCENT);
        } else if (this.getY() >= this.orbitHeight()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.setPhase(Phase.ORBIT);
            this.openMap();
        }
    }

    private void tickOrbit() {
        this.setDeltaMovement(Vec3.ZERO);
        ServerPlayer pilot = this.pilot();
        if (pilot == null) {
            this.setPhase(Phase.DESCENT);
        } else {
            this.jumpHeld = pilot.getLastClientInput().jump() ? this.jumpHeld + 1 : 0;
            if (this.jumpHeld == 1) {
                this.openMap();                                               // closed the map: jump opens it again
            }
        }
    }

    private void openMap() {
        if (this.pilot() != null) {
            PacketDistributor.sendToPlayer(this.pilot(), new OpenPlanetMapPayload(this.getId()));
        }
    }

    private void tickDescent(ServerLevel level) {
        BlockPos below = this.blockPosition();
        if (!level.isLoaded(below.atY(level.getMinY()))) {        // asked inside the world: above the build limit nothing counts as loaded
            return;                                                           // the land below is still being made
        }
        double height = this.getY() - level.getHeight(Heightmap.Types.MOTION_BLOCKING, below.getX(), below.getZ());
        double wanted = -Math.clamp(0.09 + height * 0.03, 0.09, 2.4);
        double x = 0;
        double z = 0;
        ServerPlayer pilot = this.pilot();
        if (pilot != null) {
            Input input = pilot.getLastClientInput();
            if (input.jump()) {
                wanted *= 0.4;
            }
            Vec3 steer = new Vec3((input.left() ? 1 : 0) - (input.right() ? 1 : 0), 0, (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0))
                    .normalize().yRot(-pilot.getYRot() * Mth.DEG_TO_RAD).scale(STEER * Math.clamp(height / 12, 0, 1));
            x = steer.x;
            z = steer.z;
        }
        Vec3 now = this.getDeltaMovement();
        this.setDeltaMovement(Mth.lerp(0.1, now.x, x), Mth.lerp(0.25, now.y, wanted), Mth.lerp(0.1, now.z, z));
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (height < 12) {
            this.scorch(level);
        }
        if (this.onGround() || !level.getFluidState(BlockPos.containing(this.getX(), this.getY() + 0.5, this.getZ())).isEmpty()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.setPhase(Phase.IDLE);
            level.playSound(null, this, SpaceRegistry.ROCKET_TOUCHDOWN.get(), SoundSource.NEUTRAL, 1.5F, 1F);
        }
    }

    /** The exhaust burns what stands under the engine. */
    private void scorch(ServerLevel level) {
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.6, 0, 0.6).expandTowards(0, -6, 0))) {
            if (entity.getVehicle() != this && entity.getY() < this.getY() + 0.3) {
                entity.igniteForSeconds(4);
                entity.hurtServer(level, level.damageSources().source(SpaceRegistry.ROCKET_EXHAUST, this, this.pilot()), 6F);
            }
        }
    }

    /** The pilot picked a planet on the map. Everything is checked again here: the client only sends a name. */
    public void flyTo(ServerPlayer player, Identifier planetId) {
        Planet planet = Planet.byId(this.level(), planetId);
        if (this.pilot() != player || this.phase() != Phase.ORBIT || planet == null || planet.tier() > this.tier() || !(this.level() instanceof ServerLevel here)) {
            return;
        }
        if (planet.dimension().equals(here.dimension())) {
            this.setPhase(Phase.DESCENT);                                     // back down where it came from
            return;
        }
        ServerLevel target = here.getServer().getLevel(planet.dimension());
        if (target == null) {
            return;
        }
        if (!this.burn(planet.travelFuel())) {
            player.sendOverlayMessage(Component.translatable("message.ashfall_space.no_fuel", planet.travelFuel()));
            this.openMap();
            return;
        }
        this.setPhase(Phase.DESCENT);
        Vec3 arrival = new Vec3(this.getX(), target.getMaxY() + ARRIVE_ABOVE_TOP, this.getZ());
        BlockPos inside = target.getWorldBorder().clampToBounds(arrival);
        this.teleport(new TeleportTransition(target, new Vec3(inside.getX() + 0.5, arrival.y, inside.getZ() + 0.5), new Vec3(0, -1.5, 0), this.getYRot(), 0F,
                TeleportTransition.DO_NOTHING));
    }

    private void spawnExhaust() {
        boolean strong = this.phase() != Phase.COUNTDOWN;
        Vec3 speed = this.getDeltaMovement();
        for (int i = 0; i < (strong ? 14 : 5); i++) {
            double angle = this.random.nextDouble() * Math.PI * 2;
            double out = this.random.nextDouble() * 0.4;
            double x = this.getX() + Math.cos(angle) * out;
            double z = this.getZ() + Math.sin(angle) * out;
            double down = strong ? -0.9 : -0.25;
            this.level().addAlwaysVisibleParticle(ParticleTypes.FLAME, true, x, this.getY() + 0.3, z, Math.cos(angle) * 0.05, down + speed.y, Math.sin(angle) * 0.05);
            if (i % 3 == 0) {
                this.level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, this.getY() - 0.3, z, Math.cos(angle) * 0.14,
                        strong ? -0.25 : 0.02, Math.sin(angle) * 0.14);
            }
        }
    }

    // ---- being a vehicle ----

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        InteractionResult result = super.interact(player, hand, location);
        if (result != InteractionResult.PASS) {
            return result;
        }
        if (this.isFlying()) {
            return InteractionResult.PASS;
        }
        if (FluidUtil.getFirstStackContained(player.getItemInHand(hand)).is(SpaceRegistry.ROCKET_FUELS)) {
            if (this.level() instanceof ServerLevel) {
                FluidUtil.interactWithFluidHandler(player, hand, this.blockPosition(), this.tank, null);
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive()) {
            this.openMenu(player);
            return InteractionResult.SUCCESS;
        }
        if (this.isVehicle()) {
            return InteractionResult.PASS;
        }
        if (!this.level().isClientSide()) {
            player.setYRot(this.getYRot());
            return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        return InteractionResult.SUCCESS;
    }

    public void openMenu(Player player) {
        if (player instanceof ServerPlayer server) {
            server.openMenu(new SimpleMenuProvider((id, inventory, p) -> new RocketMenu(id, inventory, this), this.getDisplayName()) {
                @Override
                public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
                    buffer.writeVarInt(RocketEntity.this.getId());
                }
            });
        }
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty() && passenger instanceof Player;
    }

    /** No controlling passenger: the server flies, the clients follow. */
    @Override
    public @Nullable LivingEntity getControllingPassenger() {
        return null;
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 3);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 door = Vec3.directionFromRotation(0, this.getYRot()).scale(this.getBbWidth() / 2 + 0.9);
        Vec3 spot = this.position().add(door);
        for (int up = 0; up < 4; up++) {
            Vec3 at = new Vec3(spot.x, Math.floor(this.getY()) + up, spot.z);
            if (this.level().noCollision(passenger, passenger.getDimensions(passenger.getPose()).makeBoundingBox(at))) {
                return at;
            }
        }
        return new Vec3(this.getX(), this.getBoundingBox().maxY, this.getZ());
    }

    @Override
    public boolean canBeCollidedWith(@Nullable Entity other) {
        return true;
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 512 * 512;
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    /** In flight only the vacuum of a command or the void takes it apart: a stray arrow must not drop the pilot from orbit. */
    @Override
    public boolean hurtServer(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float damage) {
        if (this.isFlying() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        return super.hurtServer(level, source, damage);
    }

    @Override
    protected Item getDropItem() {
        return SpaceRegistry.ROCKET_T1.get();
    }

    @Override
    public @Nullable ItemStack getPickResult() {
        return new ItemStack(this.getDropItem());
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.level().isClientSide() && reason.shouldDestroy()) {
            Containers.dropContents(this.level(), this, this.cargo);
        }
        super.remove(reason);
    }

    // ---- saving ----

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putInt("phase", this.phase().ordinal());
        output.putInt("timer", this.timer());
        this.tank.serialize(output.child("tank"));
        net.minecraft.world.ContainerHelper.saveAllItems(output, this.cargo.getItems());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        this.entityData.set(PHASE, input.getIntOr("phase", 0));
        this.entityData.set(TIMER, input.getIntOr("timer", 0));
        this.tank.deserialize(input.childOrEmpty("tank"));
        this.entityData.set(FUEL, (int) this.tank.getAmountAsLong(0));
        net.minecraft.world.ContainerHelper.loadAllItems(input, this.cargo.getItems());
    }
}
