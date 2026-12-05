package com.af9.core.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.af9.core.AF9Core;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Diagnostic for "item names are blank in tooltips and JEI": once the last tooltip handler has run, an item whose
 * tooltip is empty or whose first line (the name) is blank is logged with the name the item reports, the lang value of
 * its description id and what the tooltip held. Logs at most {@value #MAX_REPORTS} different items per session
 * ("Tooltip name probe" in latest.log). Changes nothing.
 */
@Mod.EventBusSubscriber(modid = AF9Core.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TooltipNameProbe {

    private static final int MAX_REPORTS = 25;
    private static final Set<ResourceLocation> REPORTED = new HashSet<>();
    private static boolean langLogged;

    private TooltipNameProbe() {}

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        List<Component> tooltip = event.getToolTip();
        if (!langLogged) {
            langLogged = true;
            AF9Core.LOGGER.info("Tooltip name probe: lang item.minecraft.stick='{}' item.gtceu.programmed_circuit='{}'"
                    + " tagprefix.ingot='{}' material.gtceu.iron='{}' af9.tooltip.page='{}'",
                    I18n.get("item.minecraft.stick"), I18n.get("item.gtceu.programmed_circuit"),
                    I18n.get("tagprefix.ingot"), I18n.get("material.gtceu.iron"), I18n.get("af9.tooltip.page"));
        }
        boolean blank = tooltip.isEmpty() || tooltip.get(0).getString().isBlank();
        if (!blank || REPORTED.size() >= MAX_REPORTS) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !REPORTED.add(id)) return;
        String hover;
        try {
            hover = stack.getHoverName().getString();
        } catch (Throwable t) {
            hover = "threw " + t;
        }
        AF9Core.LOGGER.warn("Tooltip name probe: {} has a blank tooltip name: tooltip lines={}, first='{}', hoverName='{}',"
                + " descriptionId={} -> lang='{}'", id, tooltip.size(),
                tooltip.isEmpty() ? "" : tooltip.get(0).getString(), hover, stack.getDescriptionId(),
                I18n.get(stack.getDescriptionId()));
    }
}
