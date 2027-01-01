package com.gregtechceu.gtceu.client;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.item.tool.ToolHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.components.debug.DebugGroups;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Shows the state of the machine that is looked at on the debug screen, below the other information about the block. */
public class MachineDebugEntry implements DebugScreenEntry {

    public static final ResourceKey<DebugScreenEntry> KEY = ResourceKey.create(ClientRegistries.DEBUG_SCREEN_ENTRY,
            GTCEu.id("looking_at_machine"));

    @Override
    public void display(DebugScreenDisplayer displayer, @Nullable Level serverOrClientLevel,
                        @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == null || mc.level == null) return;

        var hit = ToolHelper.entityPickBlock(mc.getCameraEntity(), 20.0, 0, false);
        if (hit.getType() == HitResult.Type.MISS) return;
        if (!(mc.level.getBlockEntity(hit.getBlockPos()) instanceof MetaMachine machine)) return;

        List<String> lines = new ArrayList<>();
        machine.addDebugOverlayText(lines::add);
        displayer.addToGroup(DebugGroups.LOOKING_AT_BLOCK, lines);
    }
}
