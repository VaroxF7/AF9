package com.ashfall.space.item;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.ashfall.space.SpaceRegistry;

/** The air in the two bottles on the back of the suit, counted in ticks of breathing and kept on the chest piece. */
public final class SpaceSuit {
    /** Twenty minutes. */
    public static final int CAPACITY = 20 * 60 * 20;
    /** A minute of standing in good air fills an empty suit. */
    public static final int REFILL_PER_SECOND = CAPACITY / 60;

    private SpaceSuit() {}

    public static boolean isWorn(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.HEAD).is(SpaceRegistry.SPACE_HELMET) && entity.getItemBySlot(EquipmentSlot.CHEST).is(SpaceRegistry.SPACE_SUIT)
                && entity.getItemBySlot(EquipmentSlot.LEGS).is(SpaceRegistry.SPACE_LEGGINGS) && entity.getItemBySlot(EquipmentSlot.FEET).is(SpaceRegistry.SPACE_BOOTS);
    }

    public static int air(ItemStack chest) {
        return chest.getOrDefault(SpaceRegistry.AIR, 0);
    }

    public static int air(LivingEntity entity) {
        return air(entity.getItemBySlot(EquipmentSlot.CHEST));
    }

    /** Fills the worn suit; returns how much went in. */
    public static int addAir(LivingEntity entity, int ticks) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.is(SpaceRegistry.SPACE_SUIT)) {
            return 0;
        }
        int added = Math.min(ticks, CAPACITY - air(chest));
        if (added > 0) {
            chest.set(SpaceRegistry.AIR, air(chest) + added);
        }
        return Math.max(0, added);
    }

    /** Breathes from the suit; false when it is empty. */
    public static boolean useAir(LivingEntity entity, int ticks) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        int air = air(chest);
        if (air <= 0) {
            return false;
        }
        chest.set(SpaceRegistry.AIR, Math.max(0, air - ticks));
        return true;
    }
}
