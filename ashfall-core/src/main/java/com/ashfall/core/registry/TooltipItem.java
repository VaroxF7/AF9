package com.ashfall.core.registry;

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * An item that is a name, a texture and a few lines of tooltip: the lines are {@code <item's key>.tooltip.0}, {@code .1}
 * ... in the lang file, plain as written there (a line colours itself with formatting codes if it wants to).
 */
public class TooltipItem extends Item {

    private final int lines;

    public TooltipItem(Properties properties, int lines) {
        super(properties);
        this.lines = lines;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        addLines(getDescriptionId(), lines, tooltip);
    }

    /** The tooltip lines of a translation key, as many as it has. */
    static void addLines(String key, int lines, Consumer<Component> tooltip) {
        for (int i = 0; i < lines; i++) tooltip.accept(Component.translatable(key + ".tooltip." + i));
    }
}
