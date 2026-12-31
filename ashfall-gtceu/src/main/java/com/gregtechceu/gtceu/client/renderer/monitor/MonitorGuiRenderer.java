package com.gregtechceu.gtceu.client.renderer.monitor;

import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CentralMonitorMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.monitor.MonitorGroup;

import com.mojang.blaze3d.vertex.PoseStack;

/**
 * Meant to show the screen of a machine on the monitors.
 * GregTech has not finished this for Minecraft 1.21 yet, so it doesn't draw anything.
 */
public class MonitorGuiRenderer implements IMonitorRenderer {

    @Override
    public void render(CentralMonitorMachine machine, MonitorGroup group, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {}
}
