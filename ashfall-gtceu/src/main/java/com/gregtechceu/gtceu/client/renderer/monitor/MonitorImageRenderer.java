package com.gregtechceu.gtceu.client.renderer.monitor;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.gregtechceu.gtceu.client.util.ClientImageCache;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CentralMonitorMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.monitor.MonitorGroup;

import net.minecraft.util.LightCoordsUtil;
import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

import brachy.modularui.utils.MUIRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

public class MonitorImageRenderer implements IMonitorRenderer {

    private final String url;

    public MonitorImageRenderer(String url) {
        this.url = url;
    }

    @Override
    public void render(CentralMonitorMachine machine, MonitorGroup group, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (group.isEmpty()) return;
        BlockPos rel = group.getRow(0, machine::toRelative).get(0);
        BlockPos size = group.getRow(-1, machine::toRelative).getLast()
                .offset(-rel.getX() + 1, -rel.getY() + 1, -rel.getZ() + 1);

        poseStack.translate(rel.getX(), rel.getY(), rel.getZ());

        Identifier textureId = ClientImageCache.getOrLoadTexture(url);
        if (textureId == null) return;

        VertexConsumer consumer = buffer.getBuffer(RenderTypes.text(textureId));
        Matrix4f pose = poseStack.last().pose();

        float minX = 0, maxX = size.getX();
        float minY = 0, maxY = size.getY();

        consumer.addVertex(pose, minX, maxY, 0).setColor(0xFFFFFFFF).setUv(0, 1).setLight(LightCoordsUtil.FULL_BRIGHT);
        consumer.addVertex(pose, maxX, maxY, 0).setColor(0xFFFFFFFF).setUv(1, 1).setLight(LightCoordsUtil.FULL_BRIGHT);
        consumer.addVertex(pose, maxX, minY, 0).setColor(0xFFFFFFFF).setUv(1, 0).setLight(LightCoordsUtil.FULL_BRIGHT);
        consumer.addVertex(pose, minX, minY, 0).setColor(0xFFFFFFFF).setUv(0, 0).setLight(LightCoordsUtil.FULL_BRIGHT);
    }
}
