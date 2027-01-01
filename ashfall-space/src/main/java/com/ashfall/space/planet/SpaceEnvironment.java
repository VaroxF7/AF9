package com.ashfall.space.planet;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.minecraft.resources.Identifier;

import com.ashfall.space.AshfallSpace;
import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.entity.RocketEntity;
import com.ashfall.space.item.SpaceSuit;

/** What a planet does to living things: gravity and air. */
public final class SpaceEnvironment {
    /** Creatures that need no air (undead and the like). */
    public static final TagKey<EntityType<?>> NEEDS_NO_AIR = TagKey.create(Registries.ENTITY_TYPE, AshfallSpace.id("needs_no_air"));
    private static final Identifier GRAVITY = AshfallSpace.id("planet_gravity");
    private static final Identifier FALL = AshfallSpace.id("planet_fall_damage");
    /** Ticks between two hits of the vacuum. */
    private static final int HURT_EVERY = 20;
    private static final float HURT = 2F;

    private SpaceEnvironment() {}

    public static void register(IEventBus bus) {
        bus.addListener(SpaceEnvironment::onJoin);
        bus.addListener(SpaceEnvironment::onTick);
    }

    public static boolean hasAir(Level level, BlockPos pos) {
        Planet planet = Planet.of(level);
        return planet == null || planet.oxygen();
    }

    /** True where the lungs (or the suit) of this entity have no outside air to draw on. */
    public static boolean needsSuit(LivingEntity entity) {
        return !(entity.getVehicle() instanceof RocketEntity) && !hasAir(entity.level(), BlockPos.containing(entity.getEyePosition()));
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity living && !event.getLevel().isClientSide()) {
            Planet planet = Planet.of(event.getLevel());
            float gravity = planet == null ? 1F : planet.gravity();
            scale(living.getAttribute(Attributes.GRAVITY), GRAVITY, gravity);
            scale(living.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER), FALL, gravity);
        }
    }

    private static void scale(AttributeInstance attribute, Identifier id, float factor) {
        if (attribute == null) {
            return;
        }
        attribute.removeModifier(id);
        if (factor != 1F) {
            attribute.addTransientModifier(new AttributeModifier(id, factor - 1F, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity living) || !(living.level() instanceof ServerLevel level) || !living.isAlive()) {
            return;
        }
        if (living instanceof Player player) {
            tickPlayer(level, player);
        } else if (living.tickCount % HURT_EVERY == 0 && !living.is(NEEDS_NO_AIR) && needsSuit(living)) {
            living.hurtServer(level, level.damageSources().source(SpaceRegistry.NO_AIR), HURT);
        }
    }

    private static void tickPlayer(ServerLevel level, Player player) {
        if (player.tickCount % HURT_EVERY != 0) {
            return;
        }
        boolean suited = SpaceSuit.isWorn(player);
        if (!needsSuit(player)) {
            if (suited && hasAir(level, BlockPos.containing(player.getEyePosition()))) {
                SpaceSuit.addAir(player, SpaceSuit.REFILL_PER_SECOND);      // the suit's intake fills the bottles in breathable air
            }
            return;
        }
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        if (!suited || !SpaceSuit.useAir(player, HURT_EVERY)) {
            player.hurtServer(level, level.damageSources().source(SpaceRegistry.NO_AIR), HURT);
        }
    }
}
