package com.ashfall.core.dynamic;

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** {@code ashfall:ai_circuit_<tier>}: an AI-designed circuit; the tooltip shows the design's values. */
public class ChipItem extends Item {

    public ChipItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = ChipData.of(stack);
        if (t == null) {
            tooltip.accept(Component.translatable("item.ashfall.ai_circuit.undesigned"));
            return;
        }
        tooltip.accept(Component.translatable("item.ashfall.ai_circuit.tier", t.getStringOr("tier", "").toUpperCase()));
        tooltip.accept(Component.translatable("item.ashfall.ai_circuit.tokens", t.getIntOr("tok", 0) / 10.0));
        tooltip.accept(Component.translatable("item.ashfall.ai_circuit.energy", t.getIntOr("en", 0) / 10.0));
        tooltip.accept(Component.translatable("item.ashfall.ai_circuit.model", t.getIntOr("s", 0)));
    }
}
