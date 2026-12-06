package com.af9.core.compat.jade;

import com.af9.core.AF9Core;
import com.af9.core.datacenter.ServerRackAe2Machine;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.blockentity.networking.ControllerBlockEntity;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.TooltipPosition;
import snownee.jade.api.config.IPluginConfig;

/**
 * Jade tooltip of the AE2 Controller in AF9: the network's computing units (what the racks provide, what its members and the
 * cells in the Storage Bays use) instead of AE/FE. Only registered when AE2 is installed (see {@link AF9JadePlugin}).
 */
@SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
public enum AF9ControllerProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {

    INSTANCE;

    private static final ResourceLocation UID = new ResourceLocation(AF9Core.MOD_ID, "controller_cu");
    private static final String KEY = "af9Cu";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public int getDefaultPriority() {
        return TooltipPosition.BODY + 50;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (!(accessor.getBlockEntity() instanceof ControllerBlockEntity controller)) return;
        IGridNode node = controller.getMainNode().getNode();
        IGrid grid = node == null ? null : node.getGrid();
        CompoundTag tag = new CompoundTag();
        if (grid != null) {
            int[] load = ServerRackAe2Machine.gridLoad(grid);
            tag.putInt("racks", load[0]);
            tag.putInt("total", load[1]);
            tag.putInt("members", load[3]);
            tag.putInt("cells", load[4]);
            tag.putBoolean("powered", ServerRackAe2Machine.gridPowered(grid));
        } else {
            tag.putBoolean("none", true);
        }
        data.put(KEY, tag);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.contains(KEY)) return;
        CompoundTag tag = data.getCompound(KEY);
        if (tag.getBoolean("none")) return;
        int total = tag.getInt("total"), used = tag.getInt("members") + tag.getInt("cells");
        boolean powered = tag.getBoolean("powered");
        tooltip.add(Component.translatable("af9.ae2.jade.cu", used, total)
                .withStyle(powered ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable("af9.ae2.jade.cu_split", tag.getInt("members"), tag.getInt("cells"))
                .withStyle(ChatFormatting.GRAY));
        if (!powered) {
            tooltip.add(Component.translatable(tag.getInt("racks") == 0 ? "af9.ae2.jade.no_rack" : "af9.ae2.jade.short")
                    .withStyle(ChatFormatting.RED));
        }
    }
}
