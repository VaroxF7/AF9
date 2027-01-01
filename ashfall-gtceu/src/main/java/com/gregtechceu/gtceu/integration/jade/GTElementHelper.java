package com.gregtechceu.gtceu.integration.jade;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import snownee.jade.api.ITooltip;
import snownee.jade.api.fluid.JadeFluidObject;
import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.JadeUI;
import snownee.jade.api.view.ProgressView;

/**
 * Everything that touches Jade's screen elements. The providers are also loaded by the dedicated server, which has no
 * classes for them, so they must only be used from here.
 */
public final class GTElementHelper {

    private GTElementHelper() {}

    public static void addSmallItem(ITooltip tooltip, ItemStack stack) {
        tooltip.add(JadeUI.smallItem(stack));
    }

    public static void appendSmallItem(ITooltip tooltip, ItemStack stack) {
        tooltip.append(JadeUI.smallItem(stack));
    }

    public static void addSmallFluid(ITooltip tooltip, JadeFluidObject fluid) {
        tooltip.add(JadeUI.fluid(fluid).size(10, 10).offset(0, -1));
    }

    public static void addProgress(ITooltip tooltip, float progress, Component text, int color) {
        tooltip.add(JadeUI.progress(new ProgressView(ProgressView.Part.of(progress, color), text,
                JadeUI.progressStyle(), BoxStyle.nestedBox())));
    }
}
