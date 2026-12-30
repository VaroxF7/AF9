package com.dtteam.dynamictrees.loot.function;

import com.dtteam.dynamictrees.loot.DTLootContextParams;
import com.dtteam.dynamictrees.systems.nodemapper.NetVolumeNode;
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
public final class MultiplyBySticksCount extends LootItemConditionalFunction.ContextUser {

    public static final MapCodec<MultiplyBySticksCount> CODEC = RecordCodecBuilder.mapCodec(
            instance -> commonFields(instance)
                    .apply(instance, MultiplyBySticksCount::new));

    public MultiplyBySticksCount(Optional<Holder<LootItemCondition>> condition) {
        super(condition);
    }

    @Override
    public MapCodec<? extends LootItemConditionalFunction.ContextUser> codec() {
        return CODEC;
    }

    @Override
    public Set<ContextKey<?>> getRequiredParams() {
        return Set.of(DTLootContextParams.VOLUME);
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        final Integer volume = context.getOptional(DTLootContextParams.VOLUME);
        assert volume != null;
        stack.setCount(stack.getCount() * 8 * (volume % NetVolumeNode.Volume.VOXELSPERLOG) /
                NetVolumeNode.Volume.VOXELSPERLOG);
        return stack;
    }

    public static LootItemFunction.Builder multiplyBySticksCount() {
        return () -> new MultiplyBySticksCount(Optional.empty());
    }

}
