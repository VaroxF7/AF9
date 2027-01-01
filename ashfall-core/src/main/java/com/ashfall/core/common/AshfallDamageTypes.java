package com.ashfall.core.common;

import com.ashfall.core.AshfallCore;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.level.Level;

/**
 * Ashfall's damage types (data: data/ashfall/damage_type, tags in data/minecraft/tags/damage_types).
 */
public final class AshfallDamageTypes {

    /**
     * The light ring of a running Orbital Lithography Station: burns (fire effects), bypasses armour, enchantments and
     * potion effects; death message death.attack.ashfall.orbital_ring.
     */
    public static final ResourceKey<DamageType> ORBITAL_RING = ResourceKey.create(Registries.DAMAGE_TYPE,
            Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "orbital_ring"));

    /**
     * The magnetic field of a Dimensionally Transcendent Plasma Forge: the same damage as the ring (burns, bypasses
     * armour, enchantments and effects); death message death.attack.ashfall.dtpf_field.
     */
    public static final ResourceKey<DamageType> DTPF_FIELD = ResourceKey.create(Registries.DAMAGE_TYPE,
            Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "dtpf_field"));

    private AshfallDamageTypes() {}

    /** The forge field's damage source (plain fire if the damage type is missing from the data). */
    public static DamageSource dtpfField(Level level) {
        return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).get(DTPF_FIELD)
                .map(type -> new DamageSource(type))
                .orElseGet(() -> level.damageSources().inFire());
    }

    /** The ring's damage source (plain fire if the damage type is missing from the data). */
    public static DamageSource orbitalRing(Level level) {
        return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).get(ORBITAL_RING)
                .map(type -> new DamageSource(type))
                .orElseGet(() -> level.damageSources().inFire());
    }
}
