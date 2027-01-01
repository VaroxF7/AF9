package com.gregtechceu.gtceu.client.renderer.buffer;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import lombok.Getter;
import lombok.experimental.Accessors;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Records the vertices that are drawn into it and submits them to the renderer when it is closed.
 */
@Accessors(fluent = true)
public final class SubmitBufferSource implements MultiBufferSource, AutoCloseable {

    private static final PoseStack IDENTITY = new PoseStack();

    @Getter
    private final SubmitNodeCollector collector;
    private final Map<RenderType, RecordedVertices> buffers = new LinkedHashMap<>();

    public SubmitBufferSource(SubmitNodeCollector collector) {
        this.collector = collector;
    }

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        return buffers.computeIfAbsent(renderType, type -> new RecordedVertices());
    }

    @Override
    public void close() {
        buffers.forEach((type, vertices) -> {
            if (!vertices.isEmpty()) {
                collector.submitCustomGeometry(IDENTITY, type, (pose, buffer) -> vertices.replay(buffer));
            }
        });
        buffers.clear();
    }
}
