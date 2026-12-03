package com.af9.core.dynamic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** {@code af9:ai_model_card}: the trained model; its tooltip shows version, effort, score and the layer fingerprint. */
public class ModelCardItem extends Item {

    public ModelCardItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = ModelData.of(stack);
        if (t == null) {
            tooltip.add(Component.translatable("item.af9.ai_model_card.untrained"));
            return;
        }
        tooltip.add(Component.translatable("item.af9.ai_model_card.model", t.getString("model").toUpperCase()));
        tooltip.add(Component.translatable("item.af9.ai_model_card.version", ModelData.version(t), ModelData.effort(t)));
        int score = t.getInt("s");
        tooltip.add(Component.translatable("item.af9.ai_model_card.score", score,
                Component.translatable(score >= DynMath.APPROVED_SCORE ? "item.af9.ai_model_card.approved" :
                        "item.af9.ai_model_card.unapproved")));
        StringBuilder sb = new StringBuilder();
        for (int x : t.getIntArray("layers")) sb.append(String.format("%02d ", x));
        tooltip.add(Component.literal(sb.toString().trim()));
    }
}
