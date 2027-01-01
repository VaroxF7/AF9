package com.ashfall.core.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;

/** The space suit of Ashfall Space, by its items' ids: the mod may be absent. */
public final class SpaceSuits {

    private static final String SPACE = "ashfall_space";

    private SpaceSuits() {}

    /** Without the mod there is no suit, and nothing that hurts who wears none. */
    public static boolean available() {
        return ModList.get().isLoaded(SPACE);
    }

    public static boolean isWorn(LivingEntity entity) {
        return wears(entity, EquipmentSlot.HEAD, "space_helmet") && wears(entity, EquipmentSlot.CHEST, "space_suit") &&
                wears(entity, EquipmentSlot.LEGS, "space_leggings") && wears(entity, EquipmentSlot.FEET, "space_boots");
    }

    private static boolean wears(LivingEntity entity, EquipmentSlot slot, String item) {
        return BuiltInRegistries.ITEM.getKey(entity.getItemBySlot(slot).getItem()).equals(id(item));
    }

    /** What the vacuum of Ashfall Space does (drowning if its damage type is missing). */
    public static DamageSource noAir(ServerLevel level) {
        return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(ResourceKey.create(Registries.DAMAGE_TYPE, id("no_air"))).map(type -> new DamageSource(type))
                .orElseGet(() -> level.damageSources().drown());
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(SPACE, path);
    }
}
