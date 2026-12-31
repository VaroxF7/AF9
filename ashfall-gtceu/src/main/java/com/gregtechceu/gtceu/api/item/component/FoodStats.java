package com.gregtechceu.gtceu.api.item.component;

import net.minecraft.util.Prediction;
import com.gregtechceu.gtceu.api.item.IDefaultComponents;
import com.gregtechceu.gtceu.utils.GTUtil;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/** Makes an item edible, or drinkable. */
public class FoodStats implements IInteractionItem, IAddInformation, IDefaultComponents {

    protected final Food food;
    protected final boolean isDrink;
    @Nullable
    protected final Supplier<ItemStack> containerItem;

    public FoodStats(Food food, boolean isDrink, @Nullable Supplier<ItemStack> containerItem) {
        this.food = food;
        this.isDrink = isDrink;
        this.containerItem = containerItem;
    }

    public FoodStats(Food food) {
        this(food, false, null);
    }

    @Override
    public void addDefaultComponents(Item item, DataComponentMap.Builder components,
                                     HolderLookup.Provider registries) {
        Consumable.Builder consumable = Consumable.builder()
                .consumeSeconds(food.seconds())
                .animation(isDrink ? ItemUseAnimation.DRINK : ItemUseAnimation.EAT)
                .sound(isDrink ? SoundEvents.GENERIC_DRINK : SoundEvents.GENERIC_EAT);
        food.effects().get().forEach(consumable::onConsume);
        components.set(DataComponents.FOOD, food.properties());
        components.set(DataComponents.CONSUMABLE, consumable.build());
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltipComponents,
                                TooltipFlag isAdvanced) {
        GTUtil.addPotionTooltip(food.effects().get(), tooltipComponents);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack food, Level level, LivingEntity livingEntity) {
        var stack = IInteractionItem.super.finishUsingItem(food, level, livingEntity);
        Player player = livingEntity instanceof Player ? (Player) livingEntity : null;
        if (containerItem != null && (player == null || !player.getAbilities().instabuild)) {
            var container = containerItem.get();
            if (stack.isEmpty()) {
                return container;
            }

            if (player != null) {
                if (!player.getInventory().add(container)) {
                    player.drop(container, true, Prediction.SERVER_ONLY);
                }
            }
        }
        return stack;
    }

    /**
     * What eating does.
     *
     * @param properties how much it fills up
     * @param seconds    how long it takes
     * @param effects    effects it gives, each with a chance
     */
    public record Food(FoodProperties properties, float seconds,
                       Supplier<List<ApplyStatusEffectsConsumeEffect>> effects) {

        public static final float FAST = 0.8F;

        public static Food of(FoodProperties.Builder properties, float seconds,
                              Supplier<List<ApplyStatusEffectsConsumeEffect>> effects) {
            return new Food(properties.build(), seconds, effects);
        }
    }
}
