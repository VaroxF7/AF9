package com.ashfall.core.datacenter;

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A rack module. The rack does the work: right-click a rack with it and it slides into a free bay
 * ({@link ServerRackMachine#onUse}); the item itself only carries its type and its tooltip.
 */
public class RackModuleItem extends Item {

    public final RackModuleType type;

    public RackModuleItem(RackModuleType type, Properties properties) {
        super(properties);
        this.type = type;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("item.ashfall." + type.id + ".tooltip.0"));
        tooltip.accept(Component.translatable("ashfall.datacenter.module.hint").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
