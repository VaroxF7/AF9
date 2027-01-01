package com.gregtechceu.gtceu.common.data.materials;

import com.gregtechceu.gtceu.api.item.component.FoodStats.Food;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;

import java.util.List;

public class GTFoods {

    public static final Food CHOCOLATE = Food.of(new FoodProperties.Builder()
            .alwaysEdible().nutrition(4).saturationModifier(0.3F), Consumable.DEFAULT_CONSUME_SECONDS,
            () -> List.of(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.SPEED, 200, 1), 0.1F)));

    public static final Food DRINK = Food.of(new FoodProperties.Builder()
            .alwaysEdible().nutrition(4).saturationModifier(0.3F), Consumable.DEFAULT_CONSUME_SECONDS,
            () -> List.of(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.HASTE, 800, 1), 0.9F)));

    public static final Food DOUGH = Food.of(new FoodProperties.Builder().nutrition(1),
            Consumable.DEFAULT_CONSUME_SECONDS,
            () -> List.of(
                    new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.HUNGER, 400), 0.4F),
                    new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.POISON, 100), 0.05F)));

    public static final Food MAGNETIC_GOLDEN_CARROT = Food.of(new FoodProperties.Builder()
            .nutrition(Foods.GOLDEN_CARROT.nutrition())
            .saturationModifier(Foods.GOLDEN_CARROT.saturation())
            .alwaysEdible(), Food.FAST,
            () -> List.of(new ApplyStatusEffectsConsumeEffect(
                    new MobEffectInstance(MobEffects.HASTE, 20 * 60 * 10, 1), 1)));

    public static final Food ANTIDOTE = Food.of(new FoodProperties.Builder().alwaysEdible(), Food.FAST, List::of);

    public static void init() {}
}
