package com.gregtechceu.gtceu.client.renderer.buffer;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Hands out a buffer to draw into per render type.
 *
 * @see SubmitBufferSource
 */
public interface MultiBufferSource {

    /**
     * The positions given to this buffer have to be transformed by the pose stack already.
     */
    VertexConsumer getBuffer(RenderType renderType);

    /**
     * For things that the game draws itself, such as items and text.
     */
    SubmitNodeCollector collector();
}
