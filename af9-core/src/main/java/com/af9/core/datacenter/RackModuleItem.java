package com.af9.core.datacenter;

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
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.af9." + type.id + ".tooltip.0"));
        tooltip.add(Component.translatable("af9.datacenter.module.hint").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
