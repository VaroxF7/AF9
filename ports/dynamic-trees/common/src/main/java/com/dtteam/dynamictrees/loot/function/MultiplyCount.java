package com.dtteam.dynamictrees.loot.function;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Optional;
import java.util.Set;

/**
 * @author Harley O'Connor
 */
public final class MultiplyCount extends LootItemConditionalFunction.ContextUser {

    public static final MapCodec<MultiplyCount> CODEC = RecordCodecBuilder.mapCodec(
            instance -> commonFields(instance)
                    .and(Codec.FLOAT.fieldOf("multiplier").forGetter(c->c.multiplier))
                    .apply(instance, MultiplyCount::new));

    private final float multiplier;

    public MultiplyCount(Optional<Holder<LootItemCondition>> condition, float multiplier) {
        super(condition);
        this.multiplier = multiplier;
    }

    @Override
    public MapCodec<? extends LootItemConditionalFunction.ContextUser> codec() {
        return CODEC;
    }

    @Override
    public Set<ContextKey<?>> getRequiredParams() {
        return Set.of();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        stack.setCount((int) (stack.getCount() * multiplier));
        return stack;
    }

    public static LootItemFunction.Builder multiplyCount() {
        return () -> new MultiplyCount(Optional.empty(), 1.0F);
    }

}
