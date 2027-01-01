package com.ashfall.core.compat.jade;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.datacenter.ServerRackAe2Machine;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.blockentity.networking.ControllerBlockEntity;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.TooltipPosition;
import snownee.jade.api.config.IPluginConfig;

/**
 * Jade tooltip of the AE2 Controller in Ashfall: the network's computing units (what the racks provide, what its members and the
 * cells in the Storage Bays use) instead of AE/FE. Only registered when AE2 is installed (see {@link AshfallJadePlugin}).
 */
public enum AshfallControllerProvider implements IBlockComponentProvider {

    INSTANCE;

    private static final Identifier UID = Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "controller_cu");
    private static final String KEY = "ashfallCu";

    @Override
    public Identifier getUid() {
        return UID;
    }

    @Override
    public int getDefaultPriority() {
        return TooltipPosition.BODY + 50;
    }

    /** The server's half: Jade wants it to be an object of its own. */
    public enum Data implements IServerDataProvider<BlockAccessor> {

        INSTANCE;

        @Override
        public Identifier getUid() {
            return UID;
        }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            write(data, accessor);
        }
    }

    private static void write(CompoundTag data, BlockAccessor accessor) {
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
        CompoundTag tag = data.getCompoundOrEmpty(KEY);
        if (tag.getBooleanOr("none", false)) return;
        int total = tag.getIntOr("total", 0), used = tag.getIntOr("members", 0) + tag.getIntOr("cells", 0);
        boolean powered = tag.getBooleanOr("powered", false);
        tooltip.add(Component.translatable("ashfall.ae2.jade.cu", used, total)
                .withStyle(powered ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable("ashfall.ae2.jade.cu_split", tag.getIntOr("members", 0), tag.getIntOr("cells", 0))
                .withStyle(ChatFormatting.GRAY));
        if (!powered) {
            tooltip.add(Component.translatable(tag.getIntOr("racks", 0) == 0 ? "ashfall.ae2.jade.no_rack" : "ashfall.ae2.jade.short")
                    .withStyle(ChatFormatting.RED));
        }
    }
}
