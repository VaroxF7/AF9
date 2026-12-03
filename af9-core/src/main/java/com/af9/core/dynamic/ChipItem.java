package com.af9.core.dynamic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** {@code af9:ai_circuit_<tier>}: an AI-designed circuit; the tooltip shows the design's values. */
public class ChipItem extends Item {

    public ChipItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = ChipData.of(stack);
        if (t == null) {
            tooltip.add(Component.translatable("item.af9.ai_circuit.undesigned"));
            return;
        }
        tooltip.add(Component.translatable("item.af9.ai_circuit.tier", t.getString("tier").toUpperCase()));
        tooltip.add(Component.translatable("item.af9.ai_circuit.tokens", t.getInt("tok") / 10.0));
        tooltip.add(Component.translatable("item.af9.ai_circuit.energy", t.getInt("en") / 10.0));
        tooltip.add(Component.translatable("item.af9.ai_circuit.model", t.getInt("s")));
    }
}
