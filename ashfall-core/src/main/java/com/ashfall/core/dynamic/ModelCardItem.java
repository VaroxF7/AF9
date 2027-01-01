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

/** {@code ashfall:ai_model_card}: the trained model; its tooltip shows version, effort, score and the layer fingerprint. */
public class ModelCardItem extends Item {

    public ModelCardItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = ModelData.of(stack);
        if (t == null) {
            tooltip.accept(Component.translatable("item.ashfall.ai_model_card.untrained"));
            return;
        }
        tooltip.accept(Component.translatable("item.ashfall.ai_model_card.model", t.getStringOr("model", "").toUpperCase()));
        tooltip.accept(Component.translatable("item.ashfall.ai_model_card.version", ModelData.version(t), ModelData.effort(t)));
        int score = t.getIntOr("s", 0);
        tooltip.accept(Component.translatable("item.ashfall.ai_model_card.score", score,
                Component.translatable(score >= DynMath.APPROVED_SCORE ? "item.ashfall.ai_model_card.approved" :
                        "item.ashfall.ai_model_card.unapproved")));
        StringBuilder sb = new StringBuilder();
        for (int x : t.getIntArray("layers").orElse(new int[0])) sb.append(String.format("%02d ", x));
        tooltip.accept(Component.literal(sb.toString().trim()));
    }
}
