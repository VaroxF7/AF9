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

public final class MultiplyByTotalVolume extends LootItemConditionalFunction.ContextUser {

    public static final MapCodec<MultiplyByTotalVolume> CODEC = RecordCodecBuilder.mapCodec(
            instance -> commonFields(instance)
                    .apply(instance, MultiplyByTotalVolume::new));

    public MultiplyByTotalVolume(Optional<Holder<LootItemCondition>> condition) {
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
        float multiplier = (float)volume / NetVolumeNode.Volume.VOXELSPERLOG;
        stack.setCount(Math.round(stack.getCount() * multiplier));
        return stack;
    }

    public static LootItemFunction.Builder multiplyByTotalVolume() {
        return () -> new MultiplyByTotalVolume(Optional.empty());
    }

}
